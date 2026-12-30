# Operations and observability

LedgerBridge is a single-process, disposable banking engineering sandbox. The following signals are designed for diagnosing its behavior without exposing cross-workspace information.

| Signal | Location | Meaning |
|---|---|---|
| Health | GET /actuator/health | Aggregate API and database health, without component internals. Down returns HTTP 503. |
| Correlation | X-Request-Id / JSON requestId | Server-generated UUID; match it to the completion log. |
| Request telemetry | Micrometer timer ledgerbridge.api.requests | Count and duration by registered template, HTTP method and status class. No identifiers or payload tags. |
| Request completion | Application logs | api_request, status and duration_ms, with correlation in MDC. |
| Reconciliation | GET /api/reconciliation | Reviewer workspace invariant: net sum and cached balance mismatch count. |
| Reporting | GET /api/reports/transactions | Consistent workspace totals and posting list. |

The mobile-friendly demo displays browser-measured round-trip latency and counts responses for its own session, not host-level telemetry. Refresh health on demand. Global Actuator metrics and sensitive endpoints remain unexposed; an operator can attach an authenticated monitoring exporter in a real deployment. In-process metrics reset at restart and should not be confused with a persistent monitoring platform.

## Incident exercise

1. Verify the health endpoint and correlate a failed request by its ID.
2. If PostgreSQL is unavailable, the application uses a finite connection timeout and returns a sanitized 503 and Retry-After when possible. Retain the original financial operation key; do not automatically create a replacement key.
3. Restore the database and wait for health to return UP. Replay the exact original request, then reconcile and inspect the audit trail.
4. If the mutation is confirmed but loading balances fails, refresh the report/balances instead of issuing a new financial operation.

The CI exercise stops and restarts the disposable PostgreSQL container; a separate integration test forces a late audit-write error to validate transaction rollback. The browser test loses an already-committed response and checks that an identical replay returns the same posting. These are bounded failure-mode exercises, not high availability or disaster recovery certification.

## Alerts in a production design

A proper deployment would export the in-process metrics over a protected management channel to a time-series system, alert on sustained HTTP 5xx and database health, and alert on reconciliation mismatches. It would also require backups and tested recovery, key rotation and centralized logs. No public monitoring endpoint or production SLA is claimed here.

## Backup/restore exercise (v0.4)

The disposable CI exercise stops the API to avoid writes and scheduled cleanup during comparison, runs pg_dump in custom format and restores into a separate database on the same test server. It compares workspace/account/posting/audit counts, ledger net, mismatched balances and missing posting audits, tests restored runtime RLS, then deletes the disposable copy and restarts the API. No database dump or credentials are uploaded as artifacts. This tests logical restore, not offsite backup, point-in-time recovery, cross-region resilience or a production recovery SLA.

## Hosted demo monitoring

The Render Free service has `/actuator/health` configured as its health check and service-specific **Only failure notifications** enabled. The provider's Metrics page exposes memory, CPU and bandwidth for the available history; the private service logs are available for request correlation. The application does not expose private global metrics publicly, and no extra paid components or artificial keep-alive requests were added.

For an incident, check the service events, health, deployment commit and metrics; correlate sanitized API log entries by request ID, and run the on-demand hosted smoke workflow after recovery. The notification setting was inspected in the service dashboard; delivery of an alert was not intentionally triggered. This is passive monitoring on a free service, not independent external uptime monitoring or a guaranteed alerting SLA.
