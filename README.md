# LedgerBridge — Digital Banking API

A Java 21 / Spring Boot portfolio project for exploring an auditable, simulated banking flow. It is entirely independent of any employer, uses fictional identities and funds, and is developed with AI assistance. It does not connect to banks, payment systems, or identity-verification providers.

**Status:** private v0.4 review candidate; validation pending for the new database and recovery controls. The previous v0.3 runtime passed 19 automated tests, real Docker Compose/Chromium, controlled concurrency, database outage/recovery, automated accessibility and the enforced high/critical application-image scan. Public deployment is pending owner review and hosted validation. Not a production banking system.

![LedgerBridge v0.3 — real guided demo, captured in Chromium](docs/screenshots/ledgerbridge-v03.png)

![Reviewer report with reconciled fictional balances, filters and CSV download](docs/screenshots/ledgerbridge-report.png)

[CI run and genuine demo recording](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52590441747) · [Validation results and preserved reports](docs/VALIDATION.md#final-v03-validation--29-december-2026) (GitHub sign-in and repository access required during private review; CI artifacts have limited retention).

## What it demonstrates

- JWT bearer authentication, BCrypt passwords, role and workspace isolation.
- Fictional KYC submission and versioned reviewer decisions.
- Account opening gated by approved KYC.
- Simulated USD deposits and account-to-account transfers.
- Integer minor units, atomic transaction boundaries, no negative customer balance, and immutable-by-API balanced postings.
- Idempotent financial operations, replay detection and conflict handling.
- Audit records committed alongside business changes; reconciliation against ledger entries.
- Flyway-managed PostgreSQL schema, dedicated migration process, restricted runtime SQL privileges, Swagger/OpenAPI, Docker Compose, and integration tests.
- Manual and one-click guided walkthroughs that call the same real HTTP endpoints.
- Reviewer-scoped reporting: consistent workspace totals, filters, reference search and CSV export.
- Request correlation, bounded-cardinality Micrometer timers, structured completion logs and health diagnostics.
- Recovery of interrupted financial requests using the original idempotency key, with mutation and refresh outcomes separated.
- PostgreSQL row-level security for scoped banking records, deferred balance and audit constraints, restricted expiry cleanup, and disposable backup/restore exercise.

## Architecture

```mermaid
flowchart LR
  UI["Guided demo / Swagger"] --> API["Spring MVC API"]
  API --> Auth["JWT + identity"]
  API --> KYC["KYC and accounts"]
  API --> Ledger["Posting service"]
  Ledger --> DB[("PostgreSQL")]
  KYC --> DB
  Auth --> DB
  Ledger --> Audit["Audit / reconciliation"]
  Audit --> DB
```

A modular backend is intentional: keeping balances, postings, and audit within a single PostgreSQL transaction is easier to reason about than distributing financial consistency across microservices. See [architecture and trade-offs](docs/ARCHITECTURE.md).

## Run locally

Prerequisites: Docker with Compose v2. Copy the local environment example and supply two distinct random database passwords (schema owner and restricted runtime) and a signing secret containing at least 32 bytes. Never commit credentials.

```bash
cp .env.example .env
# Edit .env before continuing
docker compose up --build
```

- Guided walkthrough and transaction sandbox: http://localhost:8080/
- Swagger explorer: http://localhost:8080/swagger-ui.html
- Health: http://localhost:8080/actuator/health

Compose separates the one-shot Flyway migration process from the non-owner runtime database role. Compose enables disposable demonstration sessions. Each has fictional customer, recipient and reviewer roles, private accounts and a short lifetime. The guide keeps temporary credentials in memory only, hides them from the activity console and closes the workspace when restarted. API access requires an actual role-scoped bearer token. Outside the demo profile, provisioning and real financial integrations are intentionally unavailable.

## Example workflow

1. `POST /api/demo/sessions` creates a temporary workspace and returns three isolated role credentials.
2. Customer submits `{"reference":"DEMO-IDENTITY"}` to `POST /api/kyc/submissions`.
3. Reviewer approves via `POST /api/kyc/reviews/{id}/decision` with `{"decision":"APPROVED","expectedVersion":1}`.
4. Customer calls `POST /api/accounts`.
5. Deposit `{"amountMinor":25000}` using the transaction endpoint and an `Idempotency-Key` header.
6. Transfer `{"destinationAccountId":"<recipient UUID>","amountMinor":7500}` with a **different** key.
7. Repeat the identical transfer with the original key. The response reports `replayed: true` without another balance change.
8. Reviewer examines `GET /api/reconciliation`, `GET /api/ledger/postings` and `GET /api/audit`.
9. In the browser sandbox, submit a custom deposit or transfer and replay that exact request. All amounts are fictional.

Amounts use USD cents: 25000 = $250.00. A key is scoped to the authenticated actor and workspace; changing the amount or destination under an existing key returns 409.

## Tests

The integration suite requires a separate PostgreSQL database named **ledgerbridge_test**, which it truncates between tests. Never point tests at a development or production database.

```bash
TEST_DATABASE_URL=jdbc:postgresql://localhost:5432/ledgerbridge_test \
TEST_DATABASE_USER=ledgerbridge \
TEST_DATABASE_PASSWORD=ledgerbridge_test \
mvn verify
```

CI provisions Java 21 and an updated PostgreSQL 16 container, builds the real Docker Compose stack, verifies the non-root application and PostgreSQL server processes, runs desktop/mobile Chromium and controlled concurrency, and enforces known high/critical vulnerability scans for both images. Test scenarios cover KYC role/gate/version, double-entry and idempotency, reconciliation, concurrent retries and overdrafts, insufficient-funds rollback, cross-workspace access, JWT login/expiry and OpenAPI. See [validation status](docs/VALIDATION.md) for executed results. Tests are not evidence of regulatory compliance, real banking security or production capacity.

## Limitations

A simulated, single-currency, bounded demonstration. No real identity data, payments, interest, fees, account recovery, external banking rails, money laundering monitoring, production ledger immutability controls, or regulatory approvals. PostgreSQL row locks serialize writes per temporary workspace to simplify concurrency and resource limits; this is not a claim of high-throughput production scalability. Public deployment is not enabled by default.

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Security and demo boundaries](docs/SECURITY.md)
- [Threat model](docs/THREAT-MODEL.md)
- [Validation](docs/VALIDATION.md)
- [Quality gates](docs/QUALITY-GATES.md)
- [Interview guide (Spanish)](docs/INTERVIEW.es.md)

## Operations and delivery

- [Operations and observability](docs/OPERATIONS.md)
- [Deployment and release checklist](docs/DEPLOYMENT.md)
