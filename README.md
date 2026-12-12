# Purchase Tracker

## Product

We build Purchase Tracker. People track purchase requests.

## Core item

A purchase request has a UUID, a unique human business key, a title and a status. A new request starts in DRAFT. Use its UUID in API paths.

## Status table

| From | To | Decision | Business rule |
| --- | --- | --- | --- |
| DRAFT | APPROVED | Allowed | An APPROVER confirms eligibility with the budget system. |
| APPROVED | ORDERED | Allowed | Only an approved purchase may be ordered. This transition is domain-only. |
| DRAFT | ORDERED | Forbidden | Ordering would bypass budget approval. |
| ORDERED | DRAFT | Forbidden | An existing supplier order cannot be undone by editing a draft. |

## Forbidden — why

The approval guard prevents an unapproved order. The transition rule also prevents a completed order from being treated as a new draft. A forbidden move raises InvalidTransition, an IllegalStateException. Repeating an HTTP approval on an approved row returns the current representation without a second transition or budget check.

## Roles and rules

| Role | Dev-only login | Server login | Create | Read | POST /api/v1/purchase-requests/{id}/approve |
| --- | --- | --- | --- | --- | --- |
| REQUESTER | requester | buyer | Yes | Yes | 403, row unchanged |
| APPROVER | approver | manager | Yes | Yes | DRAFT to APPROVED after a successful check |

Dev users are available only with the dev profile. Server users have separate identities in prod. Each environment supplies two distinct secret passwords. There is no accounts table. JWTs use HS256, the purchase-tracker issuer and a 900-second lifetime. The page keeps its token in memory. Logout clears it and revokes the token in the running process. A restart clears the in-memory revocation list.

## Architecture

One modular monolith runs as a single Spring Boot process with one PostgreSQL database. The same origin serves the page, REST and Actuator. The Maven parent builds two modules.

- **domain** contains plain Java 21 identifiers, a sealed status hierarchy, the purchase policy, rules and outbound ports. Its only dependency is JUnit in test scope.
- **app** contains config, dto, handler, security, client and persistence. PurchaseService coordinates transactions and depends on domain ports. PurchaseJpa implements persistence with EntityManager. HttpBudgetCheck implements the external eligibility call. The approval component could later become a service behind its existing boundary.

```mermaid
flowchart TD
  UI[Browser] --> API[Spring Security and REST]
  API --> S[PurchaseService]
  S --> R[PurchasePolicy and rules]
  S --> P[PurchaseRepository]
  S --> B[BudgetCheck]
  J[PurchaseJpa] -. implements .-> P
  H[HttpBudgetCheck] -. implements .-> B
  J --> DB[(PostgreSQL)]
  H --> E[Budget API]
```

Flyway applies the original V1 under app/src/main/resources/db/migration. Hibernate validates the existing table. New schema changes require a subsequent migration. Insert and count use JPA. A uniqueness failure on flush becomes DuplicatePurchase. Two inserts with the same key in one transaction leave zero rows. Two separate registrations of the same key leave the first row intact.

## Downstream

Approval requires one POST to `/budget/check` **before** the status update, with only `{"purchaseId":"<uuid>"}` and the incoming X-Correlation-Id. The provider performs a non-reserving eligibility check. Configure APP_DOWNSTREAM_BASEURL with its base URL, without the endpoint suffix. Both timeouts default to two seconds. There is no fallback or retry.

| Provider response | API response | Saved status |
| --- | --- | --- |
| 2xx | 200 | APPROVED |
| Timeout, connection failure, 429 or 5xx | 503 DOWNSTREAM | DRAFT |
| Other 4xx | 422 DOWNSTREAM_REJECTED | DRAFT |
| Redirect | 503 DOWNSTREAM | DRAFT |

The service locks the row using JPA PESSIMISTIC_WRITE. The first successful approval commits before a concurrent caller can read the new status. Use HttpBudgetCheckTest for the real socket timeout and BudgetApprovalIntegrationTest for rollback and concurrent callers. CorrelationFilter sets one ID before security. The error body, response and outbound header share it. Logs include correlationId without purchase titles or credentials.

## Windows with Docker Desktop only

Run **Start-Easy.cmd** and click the launch button, or open **Check-Container.cmd** directly if you have already set passwords. Wait for health 200 UP. Open http://127.0.0.1:8080/ and use buyer and manager in that order. Existing manual passwords stay private and unchanged. Stop with Enter in the container window before relaunching.

Run **Verify-Docker.cmd** for a separate Maven verification using disposable PostgreSQL 16, Temurin 21 and randomly generated test credentials. Your local purchase data is not used.

## Run locally on Windows with a local JDK and Maven

Use JDK 21, Maven 3.9+, PowerShell and Docker Desktop with Linux containers. Open the root pom.xml in IntelliJ. In the project root run the following command for a **local rehearsal** with the provided WireMock fixture.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-demo.ps1 -Verify -WithBudgetStub
```

Pick two different passwords of at least 16 characters and at most 72 UTF-8 bytes. The Windows launcher reuses the encrypted credentials in `%LOCALAPPDATA%\PurchaseTracker\demo.credentials.clixml` and the existing local demo database on 127.0.0.1:15432. Use -ResetPasswords to explicitly replace the two saved login passwords. Open http://localhost:8080/ as requester or approver. Stop with Ctrl+C before switching to the container.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-demo.ps1 -Container -WithBudgetStub
```

The second command builds the Dockerfile and runs the **prod profile locally** with host.docker.internal for the laptop database. It checks health and hidden endpoints. Use buyer and manager with your corresponding local passwords. Press Enter to stop the container. WithBudgetStub is opt-in and uses synthetic data. Omit this flag and supply APP_DOWNSTREAM_BASEURL for an approved external provider. The WireMock mapping in scripts/fixtures/budget is for isolated tests only.

## Build and verify

For a manual dev run, set CSS_DB_PASSWORD, CSS_JWT_SECRET, CSS_REQUESTER_PASSWORD and CSS_APPROVER_PASSWORD in your environment. Supply PostgreSQL 16 on localhost:5432/css with user css, or set SPRING_DATASOURCE_URL and SPRING_DATASOURCE_USERNAME. Use a local database where the user can create a test schema. The test suite clears rows only in purchase_tracker_jpa_test. Run a single verification process per database.

```sh
java -version
mvn -q test
mvn -B -ntp verify
mvn spring-boot:run
```

For a standalone container build use `docker build -t purchase-tracker:local .`. On Linux, configure the prod variables below and run `bash scripts/verify-container.sh --host-network` for a loopback-only database with host.docker.internal in CSS_DB_URL. The CI-only full exercise creates a synthetic row in a disposable database.

## REST and defense

Open the page at `/` and the API contract at `/swagger-ui.html`.

1. Check `/actuator/health` for 200 UP and `/actuator/info` for the revision. Expect 404 on env, beans, heapdump, shutdown and metrics.
2. A wrong password returns 401 UNAUTHENTICATED. Sign in as the REQUESTER through POST /api/v1/auth/login. GET /api/me shows the username and authority.
3. POST /api/v1/purchase-requests with a new businessKey and title returns 201, Location and DRAFT. Read by UUID with GET /api/v1/purchase-requests/{id}. Keep the UUID.
4. Repeat the key for 409 DUPLICATE. A whitespace title produces 400 VALIDATION. A well-formed absent UUID produces 404 NOT_FOUND. Each error has code, message and correlationId.
5. Restore the original UUID and click Approve request. Expect 403 FORBIDDEN and DRAFT before and after. Log out and check that the next /api/me call returns 401.
6. Log in as the APPROVER. Approve the same UUID and read it back. With the budget API available, both responses show APPROVED. A 503 leaves DRAFT. Demonstrate failure cases with the isolated tests.

## Public deployment

- Public frontend and API origin — [Purchase Tracker](https://purchase-tracker-ino5.onrender.com/)
- PostgreSQL creation date — **2026-12-12** (Render PostgreSQL 16, Frankfurt, Free). The free database expires on 2027-01-11.
- Public health and freeze — **2026-12-12**, [health](https://purchase-tracker-ino5.onrender.com/actuator/health) returned UP on revision d0b637b. The public login page loaded. The five hidden Actuator routes returned NOT_FOUND.

The public target is one Docker web service on Render and one managed PostgreSQL database. Reuse existing team resources. The render.yaml file defines the free Frankfurt web service and references the existing purchase-tracker-db instance for the database username and password. Render generates the signing key and two login passwords. Supply the internal JDBC URL and the approved budget API base URL when applying the configuration. Keep all credential values in Render. The rehearsal uses the PR 7 branch and HTTPBingo with synthetic data only. After review and merge, switch the existing service and Blueprint to main, disable host auto-deploys and set the health check path to /actuator/health. Keep the host-provided PORT. The app binds to it with an 8080 fallback.

| Render setting | Source |
| --- | --- |
| SPRING_PROFILES_ACTIVE | prod |
| CSS_DB_URL | jdbc:postgresql://INTERNAL_HOST:5432/DATABASE with no credentials |
| CSS_DB_USER and CSS_DB_PASSWORD | Managed database credentials, separate from the local ones |
| CSS_JWT_SECRET | Random signing key of at least 32 characters |
| CSS_REQUESTER_PASSWORD and CSS_APPROVER_PASSWORD | Different private server passwords for buyer and manager |
| APP_DOWNSTREAM_BASEURL | Reachable approved budget provider base URL |

GitHub Actions runs verify on each push and PR. Linux uses Temurin 21 and PostgreSQL 16, builds the image and exercises both prod roles with a temporary WireMock fixture. Windows checks encrypted demo credentials. Deploy runs only for a successful push to main. Set the repository secret RENDER_DEPLOY_HOOK_URL and repository variable PUBLIC_APP_URL (the HTTPS origin). The hook requests the verified SHA. Public probes wait for health, matching revision, hidden routes and the frontend. They do not submit credentials or create public purchases.

For rehearsal, HTTPBingo echoes POST /anything/budget/check. A successful response simulates approval without evaluating a real budget. Use synthetic purchases only. On the public site create a draft as buyer, copy its UUID and verify that approval returns 403. Read the same draft, sign out, then use manager to approve it and verify APPROVED on read. After public health succeeds, limit changes to the permitted fixes and documentation in CHANGELOG.md. Keep Jira references, review and history in the original team repository.

[Render deploy hooks](https://render.com/docs/deploy-hooks) · [Blueprint settings](https://render.com/docs/blueprint-spec)
