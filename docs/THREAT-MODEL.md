# Threat model — fictional banking sandbox

## Scope and trust boundaries

LedgerBridge is an internet-facing portfolio candidate with temporary simulated identities, USD cents, and an isolated workspace per visitor. It is not a bank and does not accept real KYC documents, account numbers or funds.

```mermaid
flowchart LR
    U[Untrusted browser / API client] -->|HTTPS + JWT| A[HTTP API]
    A -->|Parameterized JDBC, restricted role| P[(PostgreSQL)]
    M[One-shot migration and maintenance] -->|Separate owner credential| P
    A -->|Sanitized events| L[Operator logs]
```

The browser never controls the authoritative role or workspace. Identity resolution occurs in the API; transaction-local PostgreSQL RLS provides an additional barrier for scoped records. The database owner, application runtime credential, signing secret, platform account and logs are separate trust boundaries. All test money is fictional.

| Threat / failure | Primary controls | Remaining boundary |
| --- | --- | --- |
| Unauthorized account or reviewer access | Signed audience/issuer/expiry JWT, server lookup, customer/reviewer gates, per-account ownership | No external identity provider, MFA or persistent token revocation |
| Missing workspace SQL predicate | Explicit workspace filters, RLS on financial tables and security-invoker ledger view, transaction-local scope | Arbitrary SQL with the runtime credential can set scope; identity and admission tables remain global |
| Repeated, reordered or concurrent transfer | Idempotency key and fingerprint, workspace lock, conditional debit, database constraints | Not exactly-once delivery to external systems |
| Future code writes a balance without a posting | Deferred balance-versus-journal constraint at commit, independent reconciliation | Privileged database owner can disable controls; independent monitoring is absent |
| Posting without audit | Deferred matching-audit constraint, same-transaction audit, append-only history | Privileged administrators or compromised arbitrary SQL remain outside this assurance |
| Unauthorized data erasure | Runtime no direct DELETE or expiry UPDATE, bounded cleanup functions, grace guard | Demo history is intentionally temporary; no legal retention controls |
| Malformed JSON or injection | Parameterized SQL, typed validated requests, body limit, strict parsing, escaped text rendering, CSV fixed data types | No independently conducted penetration test |
| Credential disclosure | Separate owner/runtime passwords, no-store, transient demo credentials, redacted activity, bounded logs | Platform secret handling and HTTPS still require hosted verification |
| Resource exhaustion | Workspace limits, posting quotas, login/admission budgets, connection timeout, limited body size | No distributed edge throttling or availability SLA |
| Failed database or lost HTTP response | Explicit unknown outcome and same-key replay, controlled DB restart, logical backup/restore test | No continuous offsite backup, replicated failover or disaster recovery SLA |
| Dependency/container vulnerability | Pinned scanner action, CI image scanning, dependency update configuration | Point-in-time known-vulnerability evidence only; manage hosted platform exposure separately |

## Release review

Before publishing, test the exact hosted build with two independent fictional workspaces, TLS verification for database connections, secret handling, health/error behavior and the free provider's resource limits. Review current vulnerability reports, not just the badge. Keep the external demo and documentation clearly distinguished from actual banking integration. Security findings can be reported privately to the project owner; do not publish credentials or real personal data in Issues.
