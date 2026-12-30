# Changelog

All notable portfolio releases are recorded here. LedgerBridge is a fictional banking engineering sandbox rather than a production financial service.

## 1.0.0

- Added enforceable JaCoCo line and branch coverage gates, SpotBugs/FindSecBugs checks, and a repository-tree secret scan.
- Made report posting lists immutable and added tests of bearer-only access, KYC resubmission, validation and authorization.
- Added a repeatable multi-workspace concurrency test with exact accounting and replay assertions.
- Added WebKit guided-flow and mobile emulation checks, reflow, keyboard focus, reduced-motion and touch-target checks.
- Retired the temporary privileged cloud migration workflow; removed obsolete migration secrets and enabled service-specific failure notifications.
- Retains v0.4's PostgreSQL scope enforcement and commit-time accounting guards, audit history, recovery and logical backup/restore coverage.

See [validation evidence](docs/VALIDATION.md), [quality gates](docs/QUALITY-GATES.md) and [operational guidance](docs/OPERATIONS.md) for precise results and limitations.

## 0.4

- PostgreSQL row-level security and least-privilege runtime role.
- Deferred balance consistency and matching-audit constraints.
- Controlled workspace expiry, logical backup/restore and improved unknown-outcome recovery.
- Live hosted demonstration, interactive Swagger and portfolio walkthrough.

## 0.3

- Reviewer-scoped reports, CSV export, improved browser walkthrough and recovery.
- Correlation IDs, bounded request telemetry and explicit resource limits.
- Accessibility, database restart and late-failure rollback checks.

## 0.2

- Initial double-entry API, authenticated KYC and account workflows, idempotency, reconciliation and guided browser interface.
