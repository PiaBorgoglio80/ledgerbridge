"""Bounded release smoke: two disposable workspaces, no real data or logged credentials."""
import csv
import io
import json
import os
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

BASE = os.environ.get("LEDGERBRIDGE_URL", "http://127.0.0.1:8080").rstrip("/")
parts = urllib.parse.urlsplit(BASE)
if not (
    (parts.scheme == "https" and parts.hostname and parts.hostname.endswith(".onrender.com"))
    or (parts.scheme == "http" and parts.hostname in {"localhost", "127.0.0.1"})
) or parts.username or parts.password or parts.path or parts.query or parts.fragment:
    raise SystemExit("Use the approved Render HTTPS demo origin or local disposable instance.")

class NoRedirects(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

opener = urllib.request.build_opener(NoRedirects())

def call(method, path, token=None, body=None, key=None, csv_response=False):
    headers = {"Accept": "text/csv" if csv_response else "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    if key:
        headers["Idempotency-Key"] = key
    data = None if body is None else json.dumps(body).encode()
    if body is not None:
        headers["Content-Type"] = "application/json"
    request = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with opener.open(request, timeout=30) as response:
            raw = response.read()
            result = raw.decode() if csv_response else (json.loads(raw) if raw else None)
            return response.status, result, response.headers
    except urllib.error.HTTPError as error:
        raw = error.read()
        try:
            result = json.loads(raw)
        except ValueError:
            result = {}
        return error.code, result, error.headers

def ok(*args, **kwargs):
    status, result, _ = call(*args, **kwargs)
    assert 200 <= status < 300, (args[0], args[1], status)
    return result

def wait_health():
    deadline = time.monotonic() + 180
    while time.monotonic() < deadline:
        try:
            status, result, _ = call("GET", "/actuator/health")
            if status == 200 and result.get("status") == "UP":
                return
        except (OSError, ValueError):
            pass
        time.sleep(6)
    raise AssertionError("Service health did not become UP within 3 minutes.")

wait_health()
tokens = []
try:
    first = ok("POST", "/api/demo/sessions")
    a = first["customer"]["token"]["accessToken"]
    tokens.append(a)
    ar = first["reviewer"]["token"]["accessToken"]
    second = ok("POST", "/api/demo/sessions")
    b = second["customer"]["token"]["accessToken"]
    tokens.append(b)
    br = second["reviewer"]["token"]["accessToken"]
    kyc = ok("POST", "/api/kyc/submissions", a, {"reference": "DEMO-HOSTED"})
    ok("POST", "/api/kyc/reviews/" + kyc["id"] + "/decision", ar,
       {"decision": "APPROVED", "expectedVersion": kyc["version"]})
    account = ok("POST", "/api/accounts", a)["id"]
    path = "/api/accounts/" + account
    ok("POST", path + "/deposits", a, {"amountMinor": 25000}, "hosted-deposit-key")
    body = {"destinationAccountId": first["recipientAccountId"], "amountMinor": 7500}
    posted = ok("POST", path + "/transfers", a, body, "hosted-transfer-key")
    replay = ok("POST", path + "/transfers", a, body, "hosted-transfer-key")
    assert not posted["replayed"] and replay["replayed"]
    assert posted["posting"]["id"] == replay["posting"]["id"]
    status, _, _ = call("POST", path + "/transfers", a,
                        {"destinationAccountId": second["recipientAccountId"], "amountMinor": 1},
                        "hosted-isolation-key")
    assert status == 404, ("cross-workspace destination", status)
    status, _, _ = call("GET", path + "/ledger", b)
    assert status == 404, ("cross-workspace ledger", status)
    status, error, _ = call("POST", path + "/transfers", a,
                            {"destinationAccountId": first["recipientAccountId"], "amountMinor": 999999},
                            "hosted-rejected-key")
    assert status == 409 and error["code"] == "INSUFFICIENT_FUNDS"
    assert ok("GET", "/api/accounts", a)[0]["balanceMinor"] == 17500
    assert ok("GET", "/api/reconciliation", br)["postingCount"] == 0
    assert len(ok("GET", "/api/ledger/postings", br)) == 0
    status, _, _ = call("GET", "/api/reconciliation", a)
    assert status == 403, ("customer read reviewer-only endpoint", status)
    reconciled = ok("GET", "/api/reconciliation", ar)
    assert reconciled == {"postingCount": 2, "netLedgerMinor": 0, "mismatchedAccounts": 0, "balanced": True}
    csv_result = ok("GET", "/api/reports/transactions.csv?kind=TRANSFER", ar, csv_response=True)
    assert len(list(csv.DictReader(io.StringIO(csv_result)))) == 1
    schema = ok("GET", "/v3/api-docs")
    assert "/api/accounts/{id}/transfers" in schema["paths"]
    print("Hosted API passed: two independent workspaces, authorized roles, same-key replay, rejection, reconciliation, filtered CSV, OpenAPI.")
    Path("qa/hosted-report.json").write_text(json.dumps({
        "health": "UP", "workspaces": 2, "isolation": "passed", "permissions": "passed",
        "same_key_replay": "passed", "overdraft_rejected": True,
        "customer_balance_minor": 17500, "reconciliation": reconciled, "csv": "passed", "openapi": "passed"
    }, indent=2) + "\n")
finally:
    for token in tokens:
        try:
            call("DELETE", "/api/demo/sessions/current", token)
        except (OSError, ValueError):
            pass
