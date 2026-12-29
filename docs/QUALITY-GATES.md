# Review-build quality gates

The target is demonstrable correctness, not a numerical rating or a production-bank claim.

| Area | Evidence required |
| --- | --- |
| Accounting | Double-entry invariant, integer minor units, transactional rollback, idempotency, negative balance protection, reconciliation |
| Access | Authenticated server-side roles, audience/issuer/expiry, workspace isolation, bounded input/admission and clear error contracts |
| Database | Versioned migrations, row locking, posting semantics guard, append-only active history, expired demo cleanup |
| Browser | Eight real guide steps, custom transfer and failed transfer, replay, audit/ledger/request inspection, reset, mobile, Swagger |
| Container | Build/start real Compose on fresh PostgreSQL, health endpoint, non-root app process |
| Concurrency | Controlled local burst, successful/failing transfers, identical retries, exact final balances, zero mismatches |
| Dependencies | Enforce high/critical application-image scan, document and review findings before public launch |
| Presentation | Real screenshot selection, clear architecture and run instructions, make fictional funds and limits explicit |

The review build does not promise financial regulation, production availability, end-to-end external payment idempotency, or sustained high throughput. The CI concurrency smoke checks correctness with a small synthetic workload and reports latencies for that runner only.
