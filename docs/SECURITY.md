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
