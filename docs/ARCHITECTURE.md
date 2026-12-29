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
