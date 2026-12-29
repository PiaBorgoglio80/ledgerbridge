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

## V0.2 functional validation — 29 December 2026

[CI run 52545165755](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52545165755), commit `d3ce8fb39ed8ca1ffb2e04674c4e42b8c80d9cb1`:

- 12 PostgreSQL integration tests and 2 unit tests passed; no failures, errors or skipped tests.
- The actual Docker Compose stack built, became healthy and ran the app as a non-root user.
- Chromium verified the eight-step guide, both desktop and mobile, custom transfer, rejected overdraft, idempotent replay, audit, request inspection, reset and Swagger.
- Small local concurrency test: 30 unique transfers (12 workers); 25 accepted, 5 rejected for insufficient funds. Twelve concurrent identical requests produced one posting and 11 replays. Final balances: USD 9.00 and USD 101.00; 28 postings, zero mismatched accounts, zero net ledger minor units.
- The Trivy scan completed in report-only mode and reported 31 high/critical findings (20 high, 11 critical): 6 OS, 20 Java, 5 Go binary. A successful workflow is **not** clearance to launch. The detailed report and screenshots are in the `container-validation` artifact.

The initial v0.2 browser job failed on an exact Swagger heading selector that also contained the API version; the test was corrected and rerun successfully. The latency values in the original concurrency artifact are illustrative only, not a capacity measurement.

## Security refresh — pending verification

The dependency and container findings block publication; the candidate moves to an open-source-supported Spring Boot 4.2.1 line with matching springdoc 3.3.1, Jackson 3 and Tomcat 11.0.30, uses Ubuntu Noble's Java 21 runtime with OS package updates, and changes CI to fail on high/critical application-image findings. Reference: [Spring's advisory](https://spring.io/security/cve-2026-59414/) and [Spring Boot 4.2.1 release](https://spring.io/blog/2026/12/17/spring-boot-4-2-1-available-now/). These changes must pass the full regression suite and a fresh scan before a public demo is considered. No security sign-off is implied.

Cloud hosting, independently reviewed security, regulatory compliance and production capacity are not verified.
