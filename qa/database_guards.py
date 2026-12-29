"""Observe database-level isolation, commit guards and backup restore in disposable CI."""
import json
import subprocess
import urllib.request
import urllib.error
import uuid
from pathlib import Path

BASE = "http://127.0.0.1:8080"

def request(method, path, token=None, body=None, key=None):
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    if body is not None:
        headers["Content-Type"] = "application/json"
    if key:
        headers["Idempotency-Key"] = key
    req = urllib.request.Request(BASE + path, method=method, headers=headers,
                                data=None if body is None else json.dumps(body).encode())
    with urllib.request.urlopen(req, timeout=20) as resp:
        raw = resp.read()
        return json.loads(raw) if raw else {}

def pg(sql, *, runtime=False, database="ledgerbridge", fail=None):
    # Local CI container only. No credentials or database dump are printed.
    args = ["docker", "compose", "exec", "-T", "postgres"]
    if runtime:
        args += ["sh", "-c", 'PGPASSWORD="$APP_DATABASE_PASSWORD" exec psql -h 127.0.0.1 -U ledgerbridge_app -d "$1" -Atq -v ON_ERROR_STOP=1', "psql", database]
    else:
        args += ["psql", "-U", "ledgerbridge", "-d", database, "-Atq", "-v", "ON_ERROR_STOP=1"]
    result = subprocess.run(args, input=sql, text=True, capture_output=True, timeout=30)
    if fail:
        assert result.returncode != 0 and fail in result.stderr, (fail, result.returncode, result.stderr[:500])
        return ""
    assert result.returncode == 0, result.stderr[:500]
    return result.stdout.strip()

def provision(label):
    s = request("POST", "/api/demo/sessions")
    customer = s["customer"]["token"]["accessToken"]
    reviewer = s["reviewer"]["token"]["accessToken"]
    k = request("POST", "/api/kyc/submissions", customer, {"reference": "DEMO-" + label})
    request("POST", "/api/kyc/reviews/" + k["id"] + "/decision", reviewer,
            {"decision": "APPROVED", "expectedVersion": k["version"]})
    a = request("POST", "/api/accounts", customer)["id"]
    result = request("POST", f"/api/accounts/{a}/deposits", customer, {"amountMinor": 25000}, "guard-deposit-" + label)
    assert not result["replayed"]
    return s, customer, reviewer, a

def scope(workspace):
    uuid.UUID(workspace)
    return f"BEGIN; SET LOCAL ledgerbridge.workspace_id = '{workspace}';"

first = provision("GUARD1")
second = provision("GUARD2")
s, customer, reviewer, account = first
other, other_customer, other_reviewer, other_account = second
w, w2 = s["workspaceId"], other["workspaceId"]
try:
    # A query with NO workspace filter must not expose rows from another tenant.
    for table in ("accounts", "kyc_cases", "postings", "audit_entries", "ledger_entries"):
        assert pg(f"SELECT count(*) FROM {table};", runtime=True) == "0"
        assert pg(scope(w) + f" SELECT count(distinct workspace_id) FROM {table}; SELECT count(*) FROM {table} WHERE workspace_id='{w2}'; COMMIT;",
                  runtime=True).splitlines() == ["1", "0"]
    assert pg(scope(w) + f" SELECT balance_minor FROM accounts WHERE id='{account}'; COMMIT; SELECT count(*) FROM accounts;",
              runtime=True).splitlines() == ["25000", "0"]
    assert pg(scope(w) + f" UPDATE accounts SET balance_minor=balance_minor+1 WHERE id='{other_account}' RETURNING id; COMMIT;",
              runtime=True) == ""
    pg(scope(w) + f" INSERT INTO audit_entries(workspace_id,actor_id,action,subject_id,detail) VALUES ('{w2}','{other['reviewer']['token']['userId']}','TEST','{w2}','must not insert'); COMMIT;",
       runtime=True, fail="row-level security policy")
    assert pg(scope(w) + " ROLLBACK; SELECT count(*) FROM accounts;", runtime=True) == "0"
    pg(scope(w) + f" UPDATE accounts SET balance_minor=balance_minor+1 WHERE id='{account}'; COMMIT;",
       runtime=True, fail="Account balance does not match ledger")
    pg(scope(w) + f" DELETE FROM accounts WHERE id='{account}'; COMMIT;", runtime=True, fail="permission denied")
    pg(scope(w) + f" UPDATE workspaces SET expires_at=now()-interval '1 day' WHERE id='{w}'; COMMIT;",
       runtime=True, fail="permission denied")
    assert request("GET", "/api/accounts", customer)[0]["balanceMinor"] == 25000
    assert request("GET", "/api/reconciliation", reviewer)["balanced"]
    # A predictable report from the restored snapshot, including history and scopes.
    summary_sql = """
        SELECT json_build_object(
            'workspaces',(SELECT count(*) FROM workspaces),
            'accounts',(SELECT count(*) FROM accounts),
            'postings',(SELECT count(*) FROM postings),
            'audit_entries',(SELECT count(*) FROM audit_entries),
            'mismatches',(SELECT count(*) FROM accounts a WHERE a.balance_minor::numeric<>
                (SELECT coalesce(sum(e.delta_minor),0) FROM ledger_entries e WHERE e.workspace_id=a.workspace_id AND e.account_id=a.id)),
            'net_ledger_minor',(SELECT coalesce(sum(delta_minor),0) FROM ledger_entries),
            'missing_audit',(SELECT count(*) FROM postings p WHERE NOT EXISTS
                (SELECT FROM audit_entries e WHERE e.workspace_id=p.workspace_id AND e.actor_id=p.actor_id
                 AND e.subject_id=p.id AND e.action=p.kind||'_POSTED'))
        );
    """
    # Pause the service to prove a stable, consistent backup/restore without
    # scheduled cleanup or concurrent API writes. Never restore over the source.
    subprocess.run(["docker","compose","stop","-t","10","api"],check=True,timeout=40)
    try:
        source = json.loads(pg(summary_sql))
        subprocess.run(["docker","compose","exec","-T","postgres","sh","-eu","-c",
                        "pg_dump -U ledgerbridge -Fc ledgerbridge -f /tmp/ledgerbridge-ci.dump; "
                        "createdb -U ledgerbridge ledgerbridge_restore; "
                        "pg_restore -U ledgerbridge --exit-on-error -d ledgerbridge_restore /tmp/ledgerbridge-ci.dump; "
                        "rm -f /tmp/ledgerbridge-ci.dump"],check=True,timeout=90)
        restored = json.loads(pg(summary_sql, database="ledgerbridge_restore"))
        assert source == restored and restored["mismatches"] == 0 and restored["net_ledger_minor"] == 0 and restored["missing_audit"] == 0
        assert pg("SELECT count(*) FROM accounts;", runtime=True, database="ledgerbridge_restore") == "0"
        assert pg(scope(w) + f" SELECT balance_minor FROM accounts WHERE id='{account}'; COMMIT;",
                  runtime=True, database="ledgerbridge_restore") == "25000"
    finally:
        subprocess.run(["docker","compose","exec","-T","postgres","sh","-c",
                        "dropdb -U ledgerbridge --if-exists ledgerbridge_restore; rm -f /tmp/ledgerbridge-ci.dump"],
                       check=False,timeout=30)
        subprocess.run(["docker","compose","start","api"],check=True,timeout=40)
        import time
        end=time.monotonic()+60
        while time.monotonic()<end:
            try:
                if request("GET","/actuator/health").get("status")=="UP": break
            except (OSError,urllib.error.URLError): pass
            time.sleep(1)
        else: raise AssertionError("API did not recover")
    # Verify controlled purge with an owner-only artificial expiry (CI fixture).
    pg(f"UPDATE workspaces SET expires_at=now()-interval '1 minute' WHERE id='{w2}';")
    pg("SELECT purge_expired_demo_workspaces();",runtime=True)
    assert pg(f"SELECT count(*) FROM workspaces WHERE id='{w2}';") == "1"
    pg(f"UPDATE workspaces SET expires_at=now()-interval '6 minutes' WHERE id='{w2}';")
    pg("SELECT purge_expired_demo_workspaces();",runtime=True)
    assert pg(f"SELECT count(*) FROM workspaces WHERE id='{w2}';") == "0"
    assert pg(f"SELECT count(*) FROM workspaces WHERE id='{w}';") == "1"
    report = {"runtime_rls_unscoped_rows":0,"cross_workspace_rows":0,
              "ledger_view_scope_enforced":True,"scope_reset_after_commit":True,"scope_reset_after_rollback":True,"cross_workspace_write_denied":True,
              "balance_tampering_rejected":True,"direct_delete_and_expiry_update_denied":True,
              "cleanup_respects_grace_period":True,"backup_restore_exact_summary_match":True,
              "restored_rls_enforced":True,"restored_summary":restored,
              "note":"Disposable local Compose only; database-level query-scope guard, not arbitrary SQL credential compromise protection or production disaster recovery."}
    Path("qa/database-guards-report.json").write_text(json.dumps(report,indent=2))
    print(json.dumps(report,indent=2))
finally:
    try: request("DELETE","/api/demo/sessions/current",customer)
    except Exception: pass
    try: request("DELETE","/api/demo/sessions/current",other_customer)
    except Exception: pass
