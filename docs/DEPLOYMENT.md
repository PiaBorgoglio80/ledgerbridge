# Deployment and release checklist

## Reproduce locally

Use Docker Compose with the environment variables from .env.example; generate independent random credentials. The compose stack binds the application to localhost and does not publish the database port. See README for commands. CI exercises an ephemeral instance and removes its volumes.

The packaged application runs as a non-root user. For a hosted demo use a Java 21-compatible container service, managed PostgreSQL 16+, secrets managed by the platform, HTTPS, and a health check against /actuator/health. Set DATABASE_URL to a JDBC PostgreSQL URL, DATABASE_USER and DATABASE_PASSWORD, a random JWT_SECRET of at least 32 bytes, and DEMO_ENABLED=true only in the demo environment. Enable TLS for a remotely hosted database as required by the provider.

No real personal or financial data should enter this app. The demonstration uses temporary workspaces and intentionally deletes expired simulated data. Do not use it for actual financial transactions.

## Public launch gates

- Owner reviews the private candidate and approves publication.
- Confirm hosting cost, quotas and data-store lifetime before creating any service or resource.
- Validate platform environment variables, TLS, minimal inbound exposure and health checks. Configure an authenticated monitoring channel if available.
- Run the actual deployed demo, Swagger, report download and isolation smoke with two separate workspaces; check logs without exposing credentials.
- Confirm automated integration/browser/concurrency/resilience/accessibility and application-image security scan for the released commit.
- Publish the architecture, limitations and real product screenshots/video in GitHub; link the live demo in the portfolio.

Free-tier availability, cold starts, database expiration and provider security settings must be checked at deployment time. The application is not a regulated bank, real-money system or production security certification. No public resource or hosting charge is authorized by this document.
