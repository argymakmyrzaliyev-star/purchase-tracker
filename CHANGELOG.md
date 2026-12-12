## Rating 2

### Unreleased

- Responsive sign-in and request screens distinguish dev and prod accounts, show the selected purchase and let the operator copy its UUID.
- Windows users can start the prod rehearsal and verify both modules through Docker Desktop without installing Maven.

- REST keeps the existing create, read and approve paths, UUIDs, status strings and error envelope.
- Domain now uses sealed status variants and two Maven modules. JPA maps the original PostgreSQL table. Flyway V1 is unchanged. Tests delete rows from an isolated schema.
- Security keeps two roles, 15-minute JWTs and separate dev and prod identities. Server passwords are supplied at runtime.
- Frontend lists both roles and dev-only usernames. Logout clears the in-memory token even on a network failure.
- Configuration retains dev and prod, health and info, and the host PORT. Info includes the deployed Git revision.
- Integration requires a successful budget check. Timeouts and rejected requests leave the draft unchanged. The same correlation ID reaches the client, provider and logs.
- Delivery includes a multi-stage Dockerfile, CI verification with temporary PostgreSQL and WireMock, and Render deployment for a verified main push.
- Freeze pending public health 200 UP. After that point, allow fixes for failing tests or missing startup variables and updates to README, diagram and CHANGELOG only. No new endpoint, table or role.

### Earlier Lab 6 work

The initial integration used a required budget check before approval, row locking, correlation logs, a non-root image, local container checks and Windows DPAPI for saved dev passwords. Earlier CI results apply to their respective commits only.
