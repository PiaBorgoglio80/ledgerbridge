# Security boundaries and operational limitations

- Role and workspace are obtained from an authenticated database identity, not request payloads or untrusted JWT role claims.
- JWTs have a 15-minute lifetime and verified HS256 signature, issuer and expiry. Every protected call checks that the corresponding workspace remains active. A random signing key (at least 32 bytes) is required. Tokens are not persisted by the guided UI.
- BCrypt hashes random fictional passwords; login errors use a generic response. This is not a production identity system: no MFA, refresh rotation, general user registration, persistent revocation or distributed login rate limiting.
- All SQL statements use parameters; composite foreign keys rule out cross-workspace references.
- Validation limits amounts, key length, and KYC references. No uploaded identity documents or real identifiers are accepted by design.
- The API requires bearer headers, not auth cookies. CSRF protection is disabled on that basis; no cross-origin access is granted.
- Demo endpoint is disabled by default. Local Compose enables it, binds the API to localhost, and uses a separate unexposed database container. Do not expose this configuration as a real payment platform.
- Demo sessions expire after 30 minutes; 24 active workspaces, 12 admissions/minute, 100 postings/workspace, maximum 1,000,000 cents per operation. Cleanup is scheduled. These are resource bounds, not robust distributed abuse prevention. Before public hosting, add edge request limits, TLS, monitoring and isolation testing.
- Same-transaction audit records contain roles and fictional resource IDs/amounts, not secrets or identity documents.
- Reconciliation detects inconsistent materialized balances. An attacker with database write access could tamper with both balances and postings; a real ledger needs role separation, backups, append-only controls and independent monitoring.

The project is not financial, accounting, security or regulatory advice. All balances and transfers are fictional.

## V2 hardening in the review build

- JWTs additionally require the ledgerbridge-api audience and an expiry claim; the configured timestamp validator has zero clock skew for this single-instance demo. The API returns a correlation ID on requests and consistent JSON for business, validation and authentication errors.
- Incoming POST bodies to the API are bounded at 8 KiB, nonempty bodies must be JSON, and Jackson rejects scalar coercion, fractional integers, duplicate JSON fields, trailing JSON values and numeric enums. Validation still enforces domain-level ranges.
- Process-wide, bounded sliding windows limit login and demo admissions without trusting spoofable forwarding headers or storing an unbounded map of IP addresses. This is intentionally coarse and can reject legitimate traffic during saturation. It is not equivalent to distributed edge throttling or resistance to slow-client DoS.
- Browser content policy restricts resources to the same origin (inline styles allowed for Swagger), excludes plugins and framing, and sets a no-referrer policy. Session tokens and fictional passwords are never persisted or displayed in the request activity panel.
- Closing a demo session expires that workspace for every role. The posting and audit records can be purged only after the expiry grace period; the database trigger is not a protection against a privileged database administrator.
- The image is scanned in CI for known high/critical library and OS vulnerabilities. Results must be reviewed; a scanner cannot establish absence of vulnerabilities or substitute for penetration testing and a security review.

## v0.3 report and operational controls

- Reviewer identity is resolved from the database; report SQL inherits workspace scope and cannot select another workspace by request parameter. CSV fields are server-generated UUIDs, fixed enums, integer minor units and ISO timestamps, which cannot inject spreadsheet formulas.
- API responses, including report errors and exports, are marked no-store. Error contracts use stable codes and request IDs instead of database messages or stack traces. A retryable 503 includes Retry-After.
- Global metrics endpoints are not accessible to demo customers or reviewers. HTTP metrics use bounded route templates, method and status class, while request logs exclude payloads, credentials, queries and raw dynamic paths. Browser-level diagnostics are explicitly not system-wide performance metrics.
- Loss of an HTTP response is an ambiguous outcome, so the browser requires replay using the original key. A confirmed mutation and an unsuccessful read refresh are separate outcomes.

## Database privilege separation

The disposable Compose stack provisions a dedicated login with no DDL, superuser, role-creation, database-creation or migration-history access. A one-shot Flyway process migrates with the owner password and exits; the HTTP API has only the runtime password and Flyway is disabled. Runtime UPDATE grants are limited to necessary columns; posting and audit history cannot be updated or truncated by the runtime role. In v0.3, expiry cleanup still required DELETE, guarded by the history trigger, and the database had no RLS. V0.4 replaces those broad privileges and introduces scoped policies as described below.

## v0.4 defence in depth

The runtime database role now has row-level policies on accounts, KYC, posting and audit tables, plus a security-invoker ledger view. A missing workspace predicate fails closed; transaction-local scope is discarded at transaction completion. Identity and workspace admission remain global. An attacker with arbitrary SQL access can set the scope, so RLS is not a substitute for credential protection or independent identity-based database tenancy.

The runtime no longer has direct DELETE or arbitrary expiry-update permission. Explicit owner functions have a fixed search path, revoked public execution, and restricted behavior: close only the current scope and purge only expired rows past grace. Deferred database checks reject cached balance changes without corresponding ledger entries and postings without matching audit. The temporary database owner can bypass controls; the owner remains restricted to migration/maintenance, and no production compliance is implied.

## v1.0 verification

The Maven verification gate performs medium/high-priority SpotBugs and FindSecBugs analysis. Six specific, reviewed analyzer warnings are excluded: five injected Spring-managed collaborators (not externally mutable user input), and the one compiled stateless CSRF configuration lambda. Nothing else is excluded. The authentication regression test proves that sending even a valid JWT as an authentication cookie does not authorize a mutation, form-encoded submissions are rejected, and the same operation succeeds with a valid Authorization bearer header. Revisit the exception if the authentication mechanism changes.

The repository's current tree is scanned for recognizable committed secret patterns. The temporary migration owner password was revoked and the three temporary Actions secret records removed. No owner credential is required by the public smoke/record workflow. This is not an entire Git-history secret audit or an independent penetration test.
