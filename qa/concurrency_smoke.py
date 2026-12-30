"""Bounded concurrency acceptance test for a local / CI demo instance only."""
import concurrent.futures
import json
import math
import os
import statistics
import time
import urllib.error
import urllib.request
from pathlib import Path

BASE = os.environ.get("LEDGERBRIDGE_URL", "http://127.0.0.1:8080")
if not BASE.startswith(("http://127.0.0.1:", "http://localhost:")):
    raise SystemExit("Concurrency smoke may only target a local CI instance.")

def call(method, path, token=None, body=None, key=None):
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    if key:
        headers["Idempotency-Key"] = key
    data = None if body is None else json.dumps(body).encode()
    if data is not None:
        headers["Content-Type"] = "application/json"
    request = urllib.request.Request(BASE+path, data=data, headers=headers, method=method)
    start = time.perf_counter()
    try:
        with urllib.request.urlopen(request, timeout=25) as response:
            raw=response.read()
            return response.status, json.loads(raw) if raw else {}, (time.perf_counter()-start)*1000
    except urllib.error.HTTPError as e:
        raw=e.read()
        return e.code, json.loads(raw) if raw else {}, (time.perf_counter()-start)*1000

def ok(*args):
    status, result, _ = call(*args)
    assert 200 <= status < 300, (status, result.get("code"))
    return result

session=ok("POST","/api/demo/sessions")
customer=session["customer"]["token"]["accessToken"]
reviewer=session["reviewer"]["token"]["accessToken"]
recipient=session["recipient"]["token"]["accessToken"]
dest=session["recipientAccountId"]
try:
    kyc=ok("POST","/api/kyc/submissions",customer,{"reference":"DEMO-LOAD"})
    ok("POST","/api/kyc/reviews/"+kyc["id"]+"/decision",reviewer,{"decision":"APPROVED","expectedVersion":kyc["version"]})
    account=ok("POST","/api/accounts",customer)["id"]
    base="/api/accounts/"+account
    ok("POST",base+"/deposits",customer,{"amountMinor":10000},"bounded-deposit-1")
    start=time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
        results=list(pool.map(lambda i:call("POST",base+"/transfers",customer,{"destinationAccountId":dest,"amountMinor":400},f"burst-transfer-{i:03}"),range(30)))
    duration=time.perf_counter()-start
    assert sum(status==200 for status,_,_ in results)==25
    assert sum(status==409 and result.get("code")=="INSUFFICIENT_FUNDS" for status,result,_ in results)==5
    assert ok("GET","/api/accounts",customer)[0]["balanceMinor"]==0
    assert ok("GET","/api/accounts",recipient)[0]["balanceMinor"]==10000
    ok("POST",base+"/deposits",customer,{"amountMinor":1000},"bounded-deposit-2")
    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
        retries=list(pool.map(lambda _:call("POST",base+"/transfers",customer,{"destinationAccountId":dest,"amountMinor":100},"burst-identical-retry"),range(12)))
    assert all(status==200 for status,_,_ in retries)
    assert len({result["posting"]["id"] for _,result,_ in retries})==1
    assert sum(not result["replayed"] for _,result,_ in retries)==1
    assert ok("GET","/api/accounts",customer)[0]["balanceMinor"]==900
    assert ok("GET","/api/accounts",recipient)[0]["balanceMinor"]==10100
    result=ok("GET","/api/reconciliation",reviewer)
    assert result["postingCount"]==28 and result["balanced"] and result["mismatchedAccounts"]==0
    times=[ms for _,_,ms in results]
    report={"workers":12,"unique_transfer_requests":30,"successful_transfers":25,"rejected_overdrafts":5,
        "identical_concurrent_requests":12,"new_postings_for_identical_requests":1,"replayed":11,
        "seconds":round(duration,3),"transfer_latency_median_ms":round(statistics.median(times),2),
        "transfer_latency_p95_ms":round(sorted(times)[math.ceil(len(times)*0.95)-1],2),
        "customer_balance_minor":900,"recipient_balance_minor":10100,"reconciliation":result,
        "note":"Small correctness-oriented local CI smoke; latency is not a production capacity benchmark."}
    Path("qa").mkdir(exist_ok=True)
    Path("qa/concurrency-report.json").write_text(json.dumps(report,indent=2))
    print(json.dumps(report,indent=2))
finally:
    call("DELETE","/api/demo/sessions/current",customer)
