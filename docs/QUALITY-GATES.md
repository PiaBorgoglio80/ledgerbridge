# Review-build quality gates

The target is demonstrable correctness, not a numerical rating or a production-bank claim.

| Area | Evidence required |
| --- | --- |
| Accounting | Double-entry invariant, integer minor units, transactional rollback, idempotency, negative balance protection, reconciliation |
| Access | Authenticated server-side roles, audience/issuer/expiry, workspace isolation, bounded input/admission and clear error contracts |
| Database | Versioned migrations, row locking, posting semantics guard, append-only active history, expired demo cleanup |
| Browser | Eight real guide steps, custom transfer and failed transfer, replay, audit/ledger/request inspection, reset, mobile, Swagger |
| Container | Build/start real Compose on fresh PostgreSQL, health endpoint, non-root app process, separate migration and restricted runtime database roles |
| Concurrency | Controlled local burst, successful/failing transfers, identical retries, exact final balances, zero mismatches |
| Dependencies | Enforce high/critical application-image scan, document and review findings before public launch |
| Reporting | Reviewer-only JSON/CSV; stable snapshot; filter/export equivalence under no intervening write; no cross-workspace data; exact minor units |
| Resilience | Late audit failure rolls back all writes; real database outage yields 503 then recovers; lost browser response replays without double posting |
| Observability | Correlated, template-based request logs and bounded Micrometer tags; public health discloses no internals; browser timings clearly scoped |
| Accessibility | Keyboard navigation/skip link and automated WCAG A/AA checks on initial and completed desktop/mobile UI; manual audit still required |
| Presentation | Real screenshot selection, clear architecture and run instructions, make fictional funds and limits explicit |

The review build does not promise financial regulation, production availability, end-to-end external payment idempotency, or sustained high throughput. The CI concurrency smoke checks correctness with a small synthetic workload and reports latencies for that runner only.

## v0.4 additional gates

- Runtime RLS fail-closed behavior on unscoped reads and ledger view; two distinct workspaces; scope reset at commit.
- Commit-time rejection of unmatched balances and postings missing an audit; test fixture verifies independent reconciliation with a privileged trigger bypass.
- Runtime direct delete/expiry mutation denied; controlled purge checks expiry grace.
- Logical backup/restore in a separate disposable database and exact invariant/count comparison.
- Browser: invalid amounts, uncertain outcomes from pre- and post-commit connection interruption, original key visible, definitive insufficient-funds rejection unlocks new movements, refresh balances without another write.

- Enforced high/critical known-vulnerability scan for both actual application and PostgreSQL container images.

## v1.0 quality gates

- JaCoCo covers all application classes. Maven `verify` rejects line coverage below 75% or branch coverage below 60%; the CI report includes package-level counters. These thresholds are a floor, not a substitute for meaningful assertions.
- SpotBugs with FindSecBugs checks medium/high-priority findings. The checked-in, narrow `config/spotbugs-exclude.xml` documents only constructor injection of shared container-managed collaborators and the intentional stateless, header-only authentication configuration. The cookie-only authentication and form-content tests protect the latter assumption. Report posting lists are defensively copied and tested. Any future cookie authentication requires reevaluating the CSRF decision.
- Trivy checks the current repository tree for secrets and both actual built images for known HIGH/CRITICAL vulnerabilities. This does not scan every commit in Git history or certify the project.
- The disposable multi-workspace test uses four isolated demo workspaces, 16 workers, 240 distinct transfer attempts and 32 identical retry requests. Exact acceptance/rejection counts, replay counts, balances, posting counts and reconciliation are asserted; HTTP latencies and completed requests per second are recorded for that run only.
- Browser tests run the full real workflow in Chromium and WebKit, with a mobile device profile; layout, skip-link focus, minimum touch-target height and reduced motion are checked separately at 320, 390 and 768 CSS pixels. Automated browser emulation is not physical-device or manual assistive-technology testing.
