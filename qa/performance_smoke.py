"""Bounded multi-workspace performance exercise, only against a disposable loopback stack."""
from concurrent.futures import ThreadPoolExecutor
from collections import Counter
from dataclasses import dataclass
import json
import math
import os
from pathlib import Path
import statistics
import time
from urllib.parse import urlsplit
import urllib.error
import urllib.request

BASE = os.getenv("LEDGERBRIDGE_URL", "http://127.0.0.1:8080").rstrip("/")
parts = urlsplit(BASE)
if parts.scheme != "http" or parts.hostname not in {"localhost", "127.0.0.1", "::1"} or parts.username or parts.password or parts.path or parts.query or parts.fragment:
    raise SystemExit("Performance exercise is restricted to a disposable loopback HTTP origin.")
if os.getenv("LEDGERBRIDGE_DISPOSABLE_PERFORMANCE") != "1":
    raise SystemExit("Explicit disposable-stack acknowledgement is required.")
# No redirects: do not allow a localhost target to forward requests to a real service.
class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
WORKSPACES = 4
WORKERS = 16
TRANSFERS = 60
DUPLICATES = 8

@dataclass(frozen=True)
class Workspace:
    customer: str
    reviewer: str
    recipient: str
    source: str
    destination: str

def call(method, path, token=None, body=None, key=None):
    headers = {"Accept":"application/json"}
    if token: headers["Authorization"] = "Bearer " + token
    if key: headers["Idempotency-Key"] = key
    payload = None if body is None else json.dumps(body).encode()
    if payload is not None: headers["Content-Type"] = "application/json"
    request = urllib.request.Request(BASE+path, data=payload, headers=headers, method=method)
    start = time.perf_counter()
    try:
        with OPENER.open(request, timeout=20) as response:
            data = response.read()
            return response.status, json.loads(data) if data else {}, (time.perf_counter()-start)*1000
    except urllib.error.HTTPError as exc:
        data = exc.read()
        return exc.code, json.loads(data) if data else {}, (time.perf_counter()-start)*1000

def ok(*args):
    status, data, _ = call(*args)
    assert 200 <= status < 300, (status, data.get("code"))
    return data

def setup(session, index):
    c = session["customer"]["token"]["accessToken"]
    r = session["reviewer"]["token"]["accessToken"]
    recipient = session["recipient"]["token"]["accessToken"]
    kyc = ok("POST","/api/kyc/submissions",c,{"reference":f"DEMO-PERF{index:02}"})
    ok("POST",f"/api/kyc/reviews/{kyc['id']}/decision",r,{"decision":"APPROVED","expectedVersion":kyc["version"]})
    source = ok("POST","/api/accounts",c)["id"]
    ok("POST",f"/api/accounts/{source}/deposits",c,{"amountMinor":4000},"performance-opening-deposit")
    return Workspace(c,r,recipient,source,session["recipientAccountId"])

def transfer(w, amount, key):
    return call("POST",f"/api/accounts/{w.source}/transfers",w.customer,
                {"destinationAccountId":w.destination,"amountMinor":amount},key)

def measure(samples, elapsed):
    times = sorted(ms for _,_,ms in samples)
    return {"requests":len(times),"elapsed_seconds":round(elapsed,3),
            "requests_per_second":round(len(times)/elapsed,2),
            "p50_ms":round(statistics.median(times),2),
            "p95_ms":round(times[math.ceil(len(times)*.95)-1],2),
            "p99_ms":round(times[math.ceil(len(times)*.99)-1],2),
            "max_ms":round(times[-1],2)}

sessions = []
workspaces = []
report = {"environment":"disposable local Docker Compose stack on CI runner",
          "workspaces":WORKSPACES,"workers":WORKERS,"unique_attempts_per_workspace":TRANSFERS,
          "duplicate_attempts_per_workspace":DUPLICATES}
try:
    for i in range(WORKSPACES):
        session = ok("POST","/api/demo/sessions")
        sessions.append(session)
        workspaces.append(setup(session,i))
    # Interleave independent workspaces; each has enough funds for exactly 40 of 60 attempts.
    tasks = [(w,i) for i in range(TRANSFERS) for w in workspaces]
    start = time.perf_counter()
    with ThreadPoolExecutor(max_workers=WORKERS) as pool:
        samples = list(pool.map(lambda t:transfer(t[0],100,f"perf-unique-{t[1]:03}"), tasks))
    report["unique"] = measure(samples,time.perf_counter()-start)
    report["unique"]["status_counts"] = dict(Counter(str(status) for status,_,_ in samples))
    for j,w in enumerate(workspaces):
        own = samples[j::WORKSPACES]
        assert sum(status == 200 and not data["replayed"] for status,data,_ in own) == 40
        assert sum(status == 409 and data.get("code") == "INSUFFICIENT_FUNDS" for status,data,_ in own) == 20
        assert ok("GET","/api/accounts",w.customer)[0]["balanceMinor"] == 0
        assert ok("GET","/api/accounts",w.recipient)[0]["balanceMinor"] == 4000
        ok("POST",f"/api/accounts/{w.source}/deposits",w.customer,{"amountMinor":100},"performance-retry-deposit")
    retry_tasks = [w for _ in range(DUPLICATES) for w in workspaces]
    start = time.perf_counter()
    with ThreadPoolExecutor(max_workers=WORKERS) as pool:
        repeats = list(pool.map(lambda w:transfer(w,25,"performance-identical-retry"),retry_tasks))
    report["retries"] = measure(repeats,time.perf_counter()-start)
    report["retries"]["new_postings"] = 0
    report["retries"]["replays"] = 0
    report["reconciliation"] = []
    for j,w in enumerate(workspaces):
        own = repeats[j::WORKSPACES]
        assert all(status == 200 for status,_,_ in own)
        assert len({data["posting"]["id"] for _,data,_ in own}) == 1
        new = sum(not data["replayed"] for _,data,_ in own)
        assert new == 1
        report["retries"]["new_postings"] += new
        report["retries"]["replays"] += len(own)-new
        assert ok("GET","/api/accounts",w.customer)[0]["balanceMinor"] == 75
        assert ok("GET","/api/accounts",w.recipient)[0]["balanceMinor"] == 4025
        result = ok("GET","/api/reconciliation",w.reviewer)
        assert result["postingCount"] == 43 and result["balanced"] and result["netLedgerMinor"] == 0 and result["mismatchedAccounts"] == 0
        report["reconciliation"].append({"workspace":j+1,"customer_minor":75,"recipient_minor":4025,**result})
    # Broad upper bound catches stuck workers, not hardware-dependent production SLAs.
    assert report["unique"]["max_ms"] < 20_000
    report["scope_note"] = "Fictional, bounded local workload; no production throughput or SLA claim."
    Path("qa/performance-report.json").write_text(json.dumps(report,indent=2)+"\n")
    print(json.dumps(report,indent=2))
finally:
    for session in sessions:
        call("DELETE","/api/demo/sessions/current",session["customer"]["token"]["accessToken"])
