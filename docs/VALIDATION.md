# Validation status

## Initial build

[CI run 52541496480](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52541496480) passed for commit `b2297f847bcd627aff0b9966eb34b4b2709b5950`. Maven built the Spring Boot application under Java 21. Flyway applied schema v1 on PostgreSQL 16.16. **7 integration tests passed, 0 failures, 0 errors, 0 skipped.**

Tests include JWT login and workspace expiry, KYC role/gate/version, duplicate-replay and conflicting-request semantics, insufficient-funds rollback, concurrent double spending, concurrent identical retries, cross-workspace authorization, OpenAPI and the guide HTML.

## Pending

The guided browser smoke script is now included in CI. Full browser validation, Docker-image smoke, a dependency/security assessment, and public deployment have not yet been verified. This is a limited fictional banking prototype, not production readiness or regulatory compliance.
