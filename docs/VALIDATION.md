# Validation status

## Initial build

[CI run 52541496480](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52541496480) passed for commit `b2297f847bcd627aff0b9966eb34b4b2709b5950`. Maven built the Spring Boot application under Java 21. Flyway applied schema v1 on PostgreSQL 16.16. **7 integration tests passed, 0 failures, 0 errors, 0 skipped.**

Tests include JWT login and workspace expiry, KYC role/gate/version, duplicate-replay and conflicting-request semantics, insufficient-funds rollback, concurrent double spending, concurrent identical retries, cross-workspace authorization, OpenAPI and the guide HTML.

## Guided walkthrough

[CI run 52541900761](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52541900761) passed on runtime/test commit `d2de568e456cd4388666fb5ff44dfc075520592f`. The 7 PostgreSQL integration tests passed again, and the packaged JAR served the real guided UI in Chromium. All eight guide steps completed:

- Customer KYC submitted and approved by reviewer.
- Account opened; USD 250.00 simulated deposit and USD 75.00 transfer.
- Replay reused its original posting; customer USD 175.00 and recipient USD 75.00.
- Reconciliation: two postings, zero mismatched accounts, net ledger zero.
- Audit trail retrieved; walkthrough restarted; mobile viewport checked at 390 × 844 without page overflow.

The run includes screenshots and test reports as the `test-reports` artifact.

## Pending

Docker-image smoke, a dependency/security assessment, deeper browser coverage, and public deployment have not yet been verified. This is a limited fictional banking prototype, not production readiness or regulatory compliance.

## V0.2 review candidate

New contract/security tests, migration guards, cleanup/revocation, custom transaction sandbox, browser tests and container/concurrency checks are included in the candidate. Results will be recorded against the tested commit when CI completes.
