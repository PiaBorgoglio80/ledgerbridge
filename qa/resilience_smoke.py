"""Exercise a real PostgreSQL outage/recovery, strictly on a disposable local Compose stack."""
import json
import subprocess
import time
import urllib.error
import urllib.request
from pathlib import Path

BASE="http://127.0.0.1:8080"

def call(method,path,token=None,body=None,key=None):
    headers={"Accept":"application/json"}
    if token:headers["Authorization"]="Bearer "+token
    if key:headers["Idempotency-Key"]=key
    if body is not None:headers["Content-Type"]="application/json"
    request=urllib.request.Request(BASE+path,data=None if body is None else json.dumps(body).encode(),headers=headers,method=method)
    try:
        with urllib.request.urlopen(request,timeout=15) as response:
            raw=response.read()
            return response.status,json.loads(raw) if raw else {},response.headers
    except urllib.error.HTTPError as error:
        raw=error.read()
        return error.code,json.loads(raw) if raw else {},error.headers

def ok(*args):
    status,result,_=call(*args)
    assert 200<=status<300,(status,result.get("code"))
    return result

def health(wanted,timeout=60):
    deadline=time.monotonic()+timeout
    while time.monotonic()<deadline:
        try:
            status,data,_=call("GET","/actuator/health")
            if data.get("status")==wanted and (status==200 if wanted=="UP" else status==503):
                return status
        except (OSError,urllib.error.URLError):
            pass
        time.sleep(1)
    raise AssertionError("Health did not reach "+wanted)

session=ok("POST","/api/demo/sessions")
customer=session["customer"]["token"]["accessToken"]
reviewer=session["reviewer"]["token"]["accessToken"]
recipient=session["recipient"]["token"]["accessToken"]
stopped=False
try:
    kyc=ok("POST","/api/kyc/submissions",customer,{"reference":"DEMO-RECOVERY"})
    ok("POST","/api/kyc/reviews/"+kyc["id"]+"/decision",reviewer,{"decision":"APPROVED","expectedVersion":kyc["version"]})
    account=ok("POST","/api/accounts",customer)["id"]
    path="/api/accounts/"+account
    ok("POST",path+"/deposits",customer,{"amountMinor":10000},"recovery-seed")
    body={"destinationAccountId":session["recipientAccountId"],"amountMinor":2500}
    stopped=True
    subprocess.run(["docker","compose","stop","-t","10","postgres"],check=True,timeout=40)
    down=health("DOWN")
    status,response,headers=call("POST",path+"/transfers",customer,body,"recovery-original-key")
    assert status==503 and response["code"]=="SERVICE_UNAVAILABLE" and response["requestId"]
    assert headers.get("Retry-After")=="3"
    assert response["requestId"]==headers.get("X-Request-Id")
    subprocess.run(["docker","compose","start","postgres"],check=True,timeout=40)
    stopped=False
    up=health("UP")
    assert ok("GET","/api/accounts",customer)[0]["balanceMinor"]==10000
    posted=ok("POST",path+"/transfers",customer,body,"recovery-original-key")
    replay=ok("POST",path+"/transfers",customer,body,"recovery-original-key")
    assert not posted["replayed"] and replay["replayed"] and posted["posting"]["id"]==replay["posting"]["id"]
    assert ok("GET","/api/accounts",customer)[0]["balanceMinor"]==7500
    assert ok("GET","/api/accounts",recipient)[0]["balanceMinor"]==2500
    reconciliation=ok("GET","/api/reconciliation",reviewer)
    assert reconciliation["balanced"] and reconciliation["postingCount"]==2
    report={"health_during_outage":down,"operation_during_outage":status,"health_after_recovery":up,
        "original_key_retry":True,"replay_same_posting":True,"customer_balance_minor":7500,"recipient_balance_minor":2500,"reconciliation":reconciliation}
    Path("qa/resilience-report.json").write_text(json.dumps(report,indent=2))
    print(json.dumps(report,indent=2))
finally:
    if stopped:subprocess.run(["docker","compose","start","postgres"],check=False,timeout=40)
    try:call("DELETE","/api/demo/sessions/current",customer)
    except Exception:pass
