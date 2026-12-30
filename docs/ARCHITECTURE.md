# Architecture decisions

## Transactional modular monolith

Spring MVC routes requests to identity and banking services. Each write takes a lock on the authenticated temporary workspace before accessing its records. The database enforces workspace-bound foreign keys and a single customer account per workspace/customer. Direct database access uses parameterized JDBC, with Flyway migrations versioning the schema. This is purposefully a small modular service, not a microservice architecture or distributed payment system.

## Balanced postings

Each posting specifies one debit account, one credit account and a strictly positive integer amount. The SQL view `ledger_entries` materializes the two signed legs logically, so they have equal magnitude and opposite sign by construction. Balances are cached in the accounts table, updated in the same transaction as the posting and audit record; reconciliation compares each balance with the sum of its entries. The simulated clearing account may become negative while customer account balances may not. All accounts are USD; no exchange rates.

```mermaid
sequenceDiagram
    participant C as Customer
    participant A as Spring API
    participant P as PostgreSQL
    C->>A: Transfer + bearer JWT + Idempotency-Key
    A->>P: Validate user/workspace, lock workspace row
    A->>P: Check ownership, recipient and existing key
    alt identical replay
      P-->>A: Existing posting
      A-->>C: replayed=true
    else new transfer
      A->>P: Reserve quota, conditional debit, credit
      A->>P: Insert balanced posting and audit record
      Note over A,P: One ACID transaction
      A-->>C: replayed=false
    end
```

Rejected business operations roll back all changes. The key has a unique database constraint scoped to the workspace and actor. The SHA-256 request fingerprint includes the operation, debit account, credit account and integer amount. A repeated key with different financial semantics is rejected. This is transaction-level idempotency, not exactly-once delivery across external systems.

## Concurrency and bounded demo scope

A workspace row lock serializes all financial and KYC writes within the temporary workspace, while distinct workspaces proceed independently. This makes quotas, cleanup and concurrency reasoning straightforward in this educational system. Conditional balance updates and check constraints defend against overdrafts. A production ledger requires more granular deterministic account locking, durable operation IDs, database privileges separating writes and reads, appropriate partitioning, reconciliation and independent recovery controls.

## Data model

```mermaid
erDiagram
  WORKSPACES ||--o{ BANK_USERS : isolates
  WORKSPACES ||--o{ ACCOUNTS : owns
  BANK_USERS ||--o| KYC_CASES : submits
  BANK_USERS o|--o| ACCOUNTS : owns
  ACCOUNTS ||--o{ POSTINGS : debit
  ACCOUNTS ||--o{ POSTINGS : credit
  POSTINGS ||--|{ LEDGER_ENTRIES : derives
  BANK_USERS ||--o{ AUDIT_ENTRIES : acts
```

Audit and posting records have no mutation endpoints. They are temporary demo records, not a legally compliant immutable general ledger. Expired workspace data is deleted by an explicit scheduled job.

## V2 guardrails and reviewer experience

The second migration protects the semantics of each posting at insertion (customer actor, deposit from clearing to its owner, transfer from its owner's account to a customer). Posting and audit history reject ordinary SQL updates and reject deletes until the workspace has expired past the cleanup grace period. These are application-level database guardrails; the database owner can still modify schema or bypass controls. Reconciliation independently detects disagreement between materialized account balances and the posting-derived entries.

The guided interface calls the same API as Swagger, follows the two sides of the most recent posting, retrieves real audit and posting lists, and can replay custom transactions after the initial tour. Session closure expires all three demo roles. A global bounded sliding window caps login/demo requests per process; database admission limits remain the authoritative cross-session capacity check. Request bodies are bounded at 8 KiB and error responses have a server-generated correlation ID.

## Reporting, operational boundaries and recovery (v0.3)

The reporting controller uses the same server-side reviewer identity and workspace scope as reconciliation. A read-only PostgreSQL `REPEATABLE READ` transaction keeps the postings and reconciliation aligned even when another request commits a movement; the finite 100-posting workspace quota makes the report complete without cursor pagination. Totals describe the unfiltered workspace, whereas the rows and CSV honor the selected type and ID fragment. The exported CSV reads a fresh consistent snapshot, so a concurrent posting between viewing and downloading may change the export.

The HTTP layer records request IDs, durations, registered route templates and status classes in Micrometer and structured logs. No token, body, query string, raw dynamic path, or workspace ID is used as a metric dimension. The public health response is intentionally minimal; process-wide metrics are not exposed to demo users. See [operations](OPERATIONS.md).

A database outage returns a retryable 503 with correlation ID. A late database constraint failure rolls back the complete financial transaction and returns a sanitized 500; either result is handled conservatively by the browser. If a response is lost after commit, an identical retry returns the original posting. A known successful write followed by a failed refresh is shown as confirmed but potentially stale, not as a failed transaction.

## Migration and runtime identities

The Compose deployment uses a short-lived Flyway migration process with schema-owner credentials, followed by the HTTP application with a restricted runtime login. The application does not receive the owner credential. SQL grants enumerate the allowed objects and constrain updates to the required mutable columns, while history protections and workspace-scoped queries remain separate layers. The integration test database uses an owner intentionally for fault injection; the actual Compose stack verifies the non-owner role and exercises the API under it.

## Database defence in depth (v0.4)

PostgreSQL RLS protects accounts, KYC cases, postings and audit records; the ledger view uses security-invoker semantics. The service binds an authenticated workspace UUID with a transaction-local setting before any scoped SQL. Reads now have transaction boundaries, including the existing repeatable-read report. The runtime cannot read unscoped banking rows. Identity lookup and workspace admission remain global by design; the migration/test owner bypasses RLS. An arbitrary SQL client holding the runtime credential can set the scope, so these policies guard against forgotten predicates, not total credential compromise.

Deferred constraint triggers independently verify cached balances against journal legs and require a matching posting audit record at commit. A future backend mistake that updates balances without corresponding postings rolls back. Direct expiry updates and deletes are no longer granted to the application: fixed-search-path, narrowly scoped owner functions close the active workspace and purge at most 24 expired demo workspaces after the grace period.

The CI restore exercise pauses the disposable API, dumps PostgreSQL, restores into a separate temporary database, checks exact accounting/history totals and restored RLS, and removes the copy. This is evidence of a reproducible restore, not a hosted backup service or production recovery objective.
