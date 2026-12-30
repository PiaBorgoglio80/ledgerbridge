# Deployment and release checklist

## Reproduce locally

Use Docker Compose with the environment variables from .env.example; generate independent random credentials. A fresh database initializes the restricted `ledgerbridge_app` login. The one-shot migrate service uses the owner secret, applies Flyway migrations, and exits before the HTTP API starts using the restricted runtime password with Flyway disabled. The owner password is not passed to the API process.

If upgrading a pre-v0.3 local sandbox with an existing data volume, initialization scripts do not run again. Provision the restricted login and its grants deliberately with the owner first, or recreate a **disposable, entirely fictional** local volume only after confirming its data can be discarded. Never delete an existing database as an implicit migration. The compose stack binds the application to localhost and does not publish the database port. See README for commands. CI exercises an ephemeral instance and removes its volumes.

The packaged application runs as a non-root user. The local database image also updates Alpine system packages and uses the native su-exec privilege-drop helper in the upstream entrypoint; the PostgreSQL server runs as its unprivileged OS user. CI scans both built images, with no vulnerability exclusions. For a hosted demo use a Java 21-compatible container service, managed PostgreSQL 16+, secrets managed by the platform, HTTPS, and a health check against /actuator/health. Provision the `ledgerbridge_app` login (or equivalent provider-supported restricted role with explicit grants) before migration. Run the same application image with the argument `--migrate-only` and owner JDBC credentials as a one-shot task. Then set DATABASE_URL to a JDBC PostgreSQL URL, DATABASE_USER and DATABASE_PASSWORD to the restricted role, SPRING_FLYWAY_ENABLED=false, a random JWT_SECRET of at least 32 bytes, and DEMO_ENABLED=true only in the demo environment. Never give the long-lived API the owner secret. Enable TLS for a remotely hosted database as required by the provider.

No real personal or financial data should enter this app. The demonstration uses temporary workspaces and intentionally deletes expired simulated data. Do not use it for actual financial transactions.

## Public launch gates

- Owner reviews the private candidate and approves publication.
- Confirm hosting cost, quotas and data-store lifetime before creating any service or resource.
- Validate platform environment variables, TLS, minimal inbound exposure and health checks. Configure an authenticated monitoring channel if available.
- Run the actual deployed demo, Swagger, report download and isolation smoke with two separate workspaces; check logs without exposing credentials.
- Confirm automated integration/browser/concurrency/resilience/accessibility and application-image security scan for the released commit.
- Publish the architecture, limitations and real product screenshots/video in GitHub; link the live demo in the portfolio.

Free-tier availability, cold starts, database expiration and provider security settings must be checked at deployment time. The application is not a regulated bank, real-money system or production security certification. No public resource or hosting charge is authorized by this document.

## Verified zero-cost hosted demo

The owner-approved hosted demo is a Render free Docker web service in Virginia plus a separate Neon Free PostgreSQL 16 database in Northern Virginia. The [public demo](https://ledgerbridge-gyag.onrender.com/) and [hosted smoke](https://github.com/PiaBorgoglio80/ledgerbridge/actions/runs/52744462044) passed on 30 December 2026. The free web service can sleep and cold-start; it shares workspace usage limits, and the database has its own storage/compute limits. Confirm existing projects, account quotas, pricing, region and service compatibility before creating anything. Do not keep the service awake with synthetic traffic. See [Render free limitations](https://render.com/docs/free), [Neon plans](https://neon.com/docs/introduction/plans) and [provider TLS guidance](https://neon.com/docs/connect/connect-securely).

1. Provision an isolated PostgreSQL database, using PostgreSQL 16-compatible features. Create a SQL login named `ledgerbridge_app` with no elevated role membership before running migrations; do not use a provider console-created elevated role for the runtime. Verify grants after migration.
2. Use the provider's direct JDBC endpoint with certificate/hostname verification and tested CA trust configuration. Supply the owner and runtime credentials separately using the platform's secret store, never in source or a pasted connection string in a public Issue.
3. Run the reviewed image's `--migrate-only` one-shot mode from a trusted maintenance environment with only owner credentials. Do not make migrations an automatic privileged startup command inside the web service.
4. Configure the web service to use the exact reviewed commit, runtime JDBC credentials, `SPRING_FLYWAY_ENABLED=false`, a generated signing secret, demo mode and the platform-provided port; health path `/actuator/health`. Check memory, cold-start, outgoing connection and monthly limits before enabling any automatic deployment.
5. Verify the hosted demo from a fresh browser, then exercise two isolated workspaces, same-key replay, rejected transfer, report and CSV, mobile layout, and API documentation. A free-tier page must tell visitors about possible cold starts. Only then publish the GitHub repository and portfolio links.

The runtime is deployed with Flyway disabled and only the least-privileged runtime login, certificate and hostname verification, a platform-generated signing secret, and the health path `/actuator/health`. The temporary migration owner password was rotated after Flyway; all three temporary migration secrets were subsequently removed from GitHub Actions settings. The retired privileged migration workflow no longer accepts an owner credential; the hosted workflow only supports smoke testing and recording. Move future one-shot migrations through a deliberately authorized maintenance environment. No paid plan was selected. The initial hosted startup failed when extra pool overrides were introduced; removing them restored the CI-tested Hikari settings. The first smoke attempt timed out during startup; the subsequent test passed. Documentation/QA/workflow edits are excluded from Render auto-deploy triggers; runtime source changes are not.
