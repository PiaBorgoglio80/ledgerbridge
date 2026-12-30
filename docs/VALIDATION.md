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

## Security refresh — validated

The dependency and container findings blocked publication; the candidate moved to an open-source-supported Spring Boot 4.2.1 line with matching springdoc 3.3.1, Jackson 3 and Tomcat 11.0.30, uses Ubuntu Noble's Java 21 runtime with OS package updates, and changes CI to fail on high/critical application-image findings. Reference: [Spring's advisory](https://spring.io/security/cve-2026-59414/) and [Spring Boot 4.2.1 release](https://spring.io/blog/2026/12/17/spring-boot-4-2-1-available-now/). [CI run 52546494149](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52546494149), runtime commit `6b0de895219b4b7b90b8bb0622ac003b03c9d679`, was rerun against the upgraded dependencies and fresh Docker image:

| Gate | Observed result |
| --- | --- |
| Maven, Java 21, PostgreSQL 16 | 14/14 tests passed (12 integration, 2 unit), zero failures/errors/skips |
| Docker Compose | Fresh build, healthy API, non-root process |
| Chromium | Desktop/mobile guide, sandbox, Swagger and replay passed |
| HTTP concurrency | 25 accepted / 5 insufficient funds; 12 identical requests → one posting, 11 replays |
| Reconciliation | 28 postings, zero mismatched accounts, net zero; customer USD 9.00, recipient USD 101.00 |
| Trivy HIGH/CRITICAL gate | 0 findings in the Ubuntu 24.04 runtime and application JAR; enforced (exit code 1 on findings) |

The source image scan covers the application image, not a deployed infrastructure or the separate PostgreSQL service image. It is a point-in-time known-vulnerability scan, not a security certification. The CI artifact contains the raw scan, concurrency report, and real screenshots. [Sandbox screenshot](screenshots/ledgerbridge-sandbox.png) records the upgraded, successfully tested build. The documentation-only follow-up does not change the tested runtime.

Publication remains pending owner review, hosting configuration, and a smoke test in the deployed environment.

Cloud hosting, independently reviewed security, regulatory compliance and production capacity are not verified.

## V0.3 review candidate

The next release adds reviewer reporting/export, bounded request telemetry, one-click walkthrough, explicit unknown-outcome recovery, deeper authorization and rollback tests, database restart verification, automated accessibility and a live-browser demo video. Run the full CI pipeline to record actual results; new checks are not claimed passed until the exact runtime commit is validated.

### First v0.3 run

[CI run 52551240783](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52551240783), runtime commit `ccfe595007b8ad1048f90611d8617bd0f0994d21`: 19/19 Maven tests (17 integration, 2 unit), container, browser, report search/export, 30-request concurrency and post-commit lost-response replay, database outage/recovery and high/critical image scan all passed. The outage returned HTTP 503, recovered to HTTP 200, then replayed one posting with unchanged reconciliation. The actual demo video was recorded. Automated accessibility found two insufficient-contrast button transition states on the completed desktop page; this prevented the full gate from passing. The next commit removes background-color interpolation and adds separate migration/runtime database privileges. Those changes require fresh CI verification.


### Final v0.3 validation — 29 December 2026

[CI run 52590441747](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52590441747) passed both jobs for runtime commit `a1199703904adccb954c5f027ba40857eeba5724`. This documents the tested runtime; the documentation/screenshot follow-up changes no application code.

| Gate | Observed result |
| --- | --- |
| Java 21 / PostgreSQL 16 / Flyway V1–V3 | 19/19 tests passed (17 integration and 2 unit); no failures, errors or skips |
| Runtime permissions | Real Compose starts; app runs non-root with a restricted SQL login and no migration-owner credential; verified no schema CREATE, posting/audit UPDATE or TRUNCATE, or Flyway history SELECT |
| Live Chromium | Guided and manual flows, Swagger, reports/search/filter, CSV, request inspection, failed transfers and post-commit lost-response recovery passed |
| Controlled concurrent requests | 30 unique transfers: 25 accepted, 5 rejected for insufficient funds; 12 identical simultaneous requests: one posting, 11 replays |
| Accounting | 28 postings in concurrency smoke, customer USD 9.00 / recipient USD 101.00, 0 mismatched accounts, net ledger zero |
| PostgreSQL outage | Health and operation returned 503; health recovered to 200; retry using original key returned the same posting, balanced ledger with no mismatches |
| Accessibility (axe-core 4.10.3) | Zero automated WCAG A/AA violations in the initial and completed states at desktop 1440 × 1050 and mobile 390 × 844. Manual accessibility review remains outside this result. |
| Trivy application image | Zero HIGH/CRITICAL findings in the Ubuntu 24.04 runtime and application JAR at scan time; enforced gate passed |
| Product evidence | Actual Chromium demo recording and five screenshots attached to the container-validation CI artifact |

Preserved machine-readable reports from this exact run: [concurrency](evidence/v0.3/concurrency-report.json), [resilience](evidence/v0.3/resilience-report.json), [automated accessibility](evidence/v0.3/accessibility-report.json), [Trivy](evidence/v0.3/trivy-report.txt). [Guided demo screenshot](screenshots/ledgerbridge-v03.png) · [Reporting screenshot](screenshots/ledgerbridge-report.png).

The application-image scan does not cover a hosted environment or the separate PostgreSQL image. Workspace isolation is enforced by the API/service layer, not database row-level security. The controlled local concurrency smoke verifies correctness, not a production capacity target. The application handles only fictional funds and identities. Public hosting, deployed smoke tests, owner review and publication remain pending.

## V0.4 candidate — pending verification

Introduces PostgreSQL RLS on scoped banking tables and the ledger view, transaction-local workspace context, commit-time cached balance and audit checks, narrowly scoped owner cleanup functions, logical backup/restore exercise and clearer browser recovery. The previous v0.3 results remain historical evidence. Do not claim new gates pass until CI runs against this exact runtime.

The first v0.4 run ([52593620032](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52593620032)) ran 21 Maven tests; 20 passed, and the expired-history cleanup test identified an unqualified table reference inside the existing trigger under the new hardened function search path. Corrected before revalidation. The Docker build also required removing its hardcoded v0.3 JAR filename. These failures are not considered release evidence.

[Second v0.4 run 52593997296](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52593997296), commit `c56c27232bda55a125d47c50eebd4eb5c54310cb`, passed 21/21 Maven tests, all live browser, concurrency, accessibility, database isolation/guard, logical restore and database outage checks. The application image had zero high/critical findings, but the newly introduced PostgreSQL image gate found **33** high/critical entries (three Alpine BusyBox package findings and 30 Go standard-library findings in the startup privilege-drop binary, including one critical). The Docker database image is updated to patch installed Alpine packages and switch the startup helper to Alpine's native su-exec utility; the server remains PostgreSQL 16. The actual image must be rescanned; no exclusions or severity changes are used.


The next image-hardening run [52595108877](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52595108877) passed both jobs, including zero high/critical findings on the rebuilt app and PostgreSQL images. The final UX polish retained the same security controls and revised navigation, completed-step language and skip-link handling.

### Final v0.4 validation — 29 December 2026

[CI run 52595476881](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52595476881) passed both jobs for runtime commit `67cd0c28eb654c0f459c3920789f3a98a19c88c2`. This documentation/evidence follow-up changes no runtime code.

| Gate | Observed result |
| --- | --- |
| Maven, Java 21, PostgreSQL 16, Flyway V1–V4 | 21/21 (19 integration, 2 unit); zero failures/errors/skips |
| Compose and privileges | Both application and PostgreSQL server run non-root; dedicated migration owner, restricted runtime DB role |
| RLS | Zero unscoped or cross-workspace rows for scoped tables; cross-workspace writes denied; view honors scope; scope resets at commit and rollback |
| Ledger commit invariants | Cached balance tamper and posting without audit rejected; both balance legs and audit roll back on failure |
| Cleanup | Direct runtime DELETE and expiry UPDATE denied; bound maintenance function respects expiry grace |
| Logical backup and restore | Restored 7 workspaces, 21 accounts, 40 postings, 73 audit records; exact source summary match, zero mismatches, net ledger zero, no missing posting audits; restored RLS verified |
| Browser | Manual and one-click walkthrough, insufficient funds, pre/post-commit lost response, visible retained operation key, safe replay, balance refresh, CSV/filter/search, keyboard skip link and section navigation, desktop/mobile and Swagger |
| Concurrent transfers | 30 unique: 25 accepted, 5 rejected; 12 simultaneous identical requests: one posting, 11 replays; zero net and balance mismatches |
| PostgreSQL outage | HTTP 503 during interruption, 200 after recovery; original key replayed the same posting without another debit |
| Automated accessibility | axe-core 4.10.3: zero violations in initial and completed desktop and mobile states |
| Application image | Trivy HIGH/CRITICAL, zero findings in runtime OS and application JAR |
| PostgreSQL image | Trivy HIGH/CRITICAL, zero findings in rebuilt Alpine database image; no exclusions |

Raw machine-readable evidence: [database isolation/backup](evidence/v0.4/database-guards-report.json), [concurrency](evidence/v0.4/concurrency-report.json), [resilience](evidence/v0.4/resilience-report.json), [accessibility](evidence/v0.4/accessibility-report.json), [application image scan](evidence/v0.4/trivy-report.txt), [database image scan](evidence/v0.4/trivy-postgres-report.txt). Actual Chromium captures: [completed sandbox](screenshots/ledgerbridge-v04-sandbox.png), [transaction report](screenshots/ledgerbridge-v04-report.png).

These are point-in-time results on a disposable local CI stack, not an independent penetration test, production banking certification, manual accessibility audit, or load/capacity benchmark. RLS protects against missing query scope, not arbitrary SQL with a compromised runtime credential. The hosted environment was subsequently validated; see the dated results below. Independent security review, manual accessibility audit, and production capacity assessment remain outside scope.


## Hosted release validation — 30 December 2026

The exact reviewed runtime commit `b873e0d56e75091a992cd8fe22f8c07bd3914bea` passed [main CI](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52688246148) and the second attempt of the [hosted release workflow](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52744462044) against the public [LedgerBridge demo](https://ledgerbridge-gyag.onrender.com/). The first Render startup exposed a Hikari property-binding problem when extra pool overrides were set; those overrides were removed, retaining the proven application configuration and direct certificate/hostname-verified JDBC connection. The initial hosted smoke attempt timed out during that failed/restarted deployment. The second deployment became healthy, and both hosted workflow steps passed. No application protections were relaxed.

| Hosted gate | Observed result |
| --- | --- |
| Flyway | V1–V4 success on Neon PostgreSQL 16; migration owner is separate, runtime role has no elevated membership or DDL |
| Runtime grants | No direct posting UPDATE, audit TRUNCATE, account DELETE, expiry UPDATE or Flyway history SELECT; scoped tables have RLS; commit-time triggers are deferred |
| API / health | HTTPS page and database health UP; real KYC, approval, deposit, transfer and reconciliation |
| Workspace/role isolation | Two independent workspaces; cross-workspace destination and ledger access blocked, customer denied reviewer-only endpoint |
| Idempotency and accounting | Identical key replay returned same posting; insufficient funds rejected; $175 customer + $75 recipient = $250; 2 postings, 0 mismatched accounts and net ledger 0 |
| Browser | Chromium manual and one-click guided flow, lost-response safe replay, errors, reporting, CSV, revocation, mobile 390 × 844, Swagger and request redaction passed |
| Evidence | [Hosted JSON report](evidence/hosted/hosted-report.json) · [Hosted report screenshot](screenshots/ledgerbridge-hosted-report.png) · [Hosted sandbox screenshot](screenshots/ledgerbridge-hosted-sandbox.png) · [Hosted mobile screenshot](screenshots/ledgerbridge-hosted-mobile.png) |

The free plans make idle cold starts and quotas material constraints; this is a portfolio demonstration, not a production banking deployment, independent penetration test, or regulatory certification. Do not add real data, synthetic keep-alives or paid resources without owner approval.

## v1.0 verification

The final runtime candidate is commit `7e73e1d51727f29f9f6404ff0c21471d9d21f2bb`. Review the [candidate CI run](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52817734553) and the downloadable `integration-test-reports` and `container-validation` artifacts. Maven verification observed:

| Gate | Observed result |
| --- | --- |
| Java 21 / PostgreSQL 16 | 25 passed, 0 failures, 0 errors, 0 skipped |
| JaCoCo lines | 341/369 = 92.4% (gate 75%) |
| JaCoCo branches | 115/162 = 71.0% (gate 60%) |
| SpotBugs + FindSecBugs | 0 remaining medium/high findings after six narrowly scoped, reviewed exclusions; see [security notes](SECURITY.md#v10-verification) |

Earlier candidate runs intentionally blocked release when static analysis found mutable report contents and framework-specific warnings. The report now takes a defensive copy, with a regression test. The static-analysis policy documents the exact shared-bean and header-only CSRF exceptions, and a new test verifies that an authentication cookie alone cannot authorize a financial operation. No global detector was disabled.

All three jobs passed on the candidate. The container-validation artifact records:

| Gate | Observed result |
| --- | --- |
| Multi-workspace concurrency | 4 isolated workspaces, 16 workers; 240 distinct transfer attempts, 160 accepted and 80 expected insufficient-funds rejections |
| Same-key retry storm | 32 requests, 4 new postings (one per workspace), 28 replays |
| Accounting | 43 postings per workspace; customer 75 cents, recipient 4,025 cents; zero net ledger and mismatched accounts in all four |
| Latency on disposable CI runner | 122.02 ms p95 for distinct transfer attempts, 58.98 ms for identical retries; 281.41 and 401.17 completed requests/s respectively (includes expected 409s; short burst, not production capacity) |
| PostgreSQL | Query-scope RLS and restricted runtime grants passed; backup/restore exact summary match, 9 workspaces, 26 accounts, 42 postings, 82 audit records, zero net/mismatches/missing audits |
| Resilience | HTTP 503 during outage, 200 after recovery; original key returned original posting without duplicate debit |
| Browser | Full Chromium and WebKit workflow, iPhone device emulation, touch targets at 320/390 and reflow/keyboard/reduced motion at 320/390/768 |
| Automated accessibility | axe-core: zero violations across four initial/completed desktop/mobile states |
| Known image vulnerabilities | Zero HIGH/CRITICAL findings in the actual application and PostgreSQL images |
| Current-tree secret scan | Passed |

Selected reports: [Java verification](evidence/v1.0/java-verification.json), [performance](evidence/v1.0/performance-report.json), [database and restore](evidence/v1.0/database-guards-report.json), [outage recovery](evidence/v1.0/resilience-report.json), [usability](evidence/v1.0/usability-report.json), [accessibility](evidence/v1.0/accessibility-report.json), [application scan](evidence/v1.0/trivy-report.txt), [database scan](evidence/v1.0/trivy-postgres-report.txt).

The test does not represent an actual iPhone device, manual accessibility audit, independent penetration test, sustained throughput or production SLA.

### Hosted v1.0.0 release — 30 December 2026

The same runtime commit passed [main CI](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52818540037). Render automatic deployment `dep-dcqlbhcl6qrc73dkujgg` is Live on that commit, and the public OpenAPI JSON independently reported version `1.0.0`. An earlier manual deployment had a delayed startup; the provider reported it live before the public API switched from 0.4. The subsequent automatic deployment of the same commit started successfully and the public version was verified. No credentials, data, hosting plan or runtime protections were changed.

A live interactive browser test against that release completed the entire eight-step guide, confirmed USD 175.00 customer / USD 75.00 recipient, exactly two postings and zero mismatched accounts. Replay did not create another entry. The real reviewer report loaded and its CSV download completed. A $999.00 fictional transfer against the $175.00 account returned HTTP 409 with "Insufficient simulated balance"; balances and posting count remained unchanged. The service diagnostics showed Operational. This is in addition to the independently automated local browser, database and fault-injection checks. The separate [hosted automated smoke run](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52820276144) was requested; check its current recorded status before treating that run as additional evidence.
