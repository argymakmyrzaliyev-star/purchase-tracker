# Purchase Tracker — CSS-3008 Lab 6

Continuation of `lab-5` in the same semester repository. One Spring Boot servlet application, Java 21, PostgreSQL 16, one `purchase_request` table and the existing REQUESTER / APPROVER roles. No new API endpoint, table, deployment, image registry or public host is introduced.

## Downstream

Approval requires **POST `/budget/check` before DRAFT becomes APPROVED**. The configured budget system receives only `{"purchaseId":"<uuid>"}` and the request's `X-Correlation-Id`; no title, username, password or bearer token is forwarded. Its contract is a **non-reserving eligibility check**: any 2xx means the purchase is eligible. The existing product has no price/amount column, so the budget system resolves the UUID itself. This project does not fabricate a real budget service.

**A timeout fails approval: HTTP 503 `DOWNSTREAM`; the database row remains DRAFT.**

| Budget system result | API result | Committed purchase status | POST attempts per request |
| --- | --- | --- | --- |
| 2xx | 200, purchase response | APPROVED | 1 |
| Timeout / connection failure / 429 / 5xx | 503 `DOWNSTREAM`, `downstream unavailable` | DRAFT | 1 |
| Other 4xx | 422 `DOWNSTREAM_REJECTED`, `downstream rejected the request` | DRAFT | 1 |
| Redirect / unexpected non-2xx | 503 `DOWNSTREAM` | DRAFT | 1; redirect not followed |
| Purchase is already APPROVED | 200, existing purchase | APPROVED | 0 |
| Purchase is ORDERED | 409 `INVALID_TRANSITION` | ORDERED | 0 |

`@Transactional` wraps a parameterized `SELECT ... FOR UPDATE`, status validation, the required check and the original conditional UPDATE. Concurrent approvals of the same UUID serialize at the database row: after the first commits, the second returns APPROVED without another budget call. A failed check throws an unchecked domain exception and rolls back. The lock lasts through the bounded HTTP call; requests for different rows can proceed independently. This is not a distributed transaction: if the remote API were changed to reserve funds, durable idempotency/reconciliation would be required. No such reservation is claimed here.

There is **no read to retry**. There is no POST retry loop, retry annotation or retry library. A later explicit approval of a still-DRAFT row may check eligibility again.

`BudgetCheck` is a plain Java domain port. `HttpBudgetCheck` is its HTTP adapter. `DownstreamUnavailable` and `DownstreamRejected` extend `RuntimeException` and import no Spring code. The Lab 4 persistence port remains. Lab 5 contained client configuration but no budget interface, so the narrow check port is introduced here.

`DownstreamClientConfiguration.downstream` uses Boot's injected `RestClient.Builder` and `DownstreamProperties(baseUrl, timeout)`. Both connect and read timeouts use that one Duration. Dev YAML remains `timeout: 2s`; only the real-socket timeout test uses 200ms. URI configuration rejects embedded credentials, queries, fragments and non-HTTP(S) schemes. The URL is operator configuration, never user input.

## Run locally on Windows

Requirements: JDK 21 (a full JDK), Maven 3.9+, Docker Desktop and the existing classroom database. Run from the directory containing `pom.xml`.

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\start-demo.ps1 -Verify
```

On the **first launch only**, choose and confirm your own permanent passwords for `requester` and `approver` (distinct, at least 16 characters). Later launches load the same passwords without prompts or automatic changes. Log in on the page with your usual username and password.

The launcher saves the passwords as encrypted Windows DPAPI SecureStrings in `%LOCALAPPDATA%\PurchaseTracker\demo.credentials.clixml`, outside the repository. Only the same Windows user on the same computer can decrypt that file. It is never printed or put into the image. The internal database password is created once and reused; the JWT signing key still changes on application restart to invalidate old sessions. The application continues to hash account passwords with BCrypt.

To deliberately change both login passwords, stop the app and run:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\start-demo.ps1 -ResetPasswords
```

An invalid confirmation leaves the saved credentials unchanged. Resetting login passwords preserves the database password and purchase records. A corrupt/unreadable credential file causes a clear startup error rather than silently replacing accounts. This saved-password launcher is Windows-only; on other systems use the manual environment-variable launch below. The first use after updating the old launcher asks you to set permanent passwords, because the previous launcher did not save them.

The existing demo database container/volume is reused and binds to `127.0.0.1:15432`. Stop the previous application before running the launcher. Pass `-DatabasePort 15433` only if the existing container has that matching loopback mapping.

Open http://localhost:8080/ and sign in as `requester` or `approver` using your permanent password. Tokens never appear in the page and are not put in localStorage/sessionStorage. The page clears the password input after submitting it. Credentials still travel to the login API, and the browser necessarily receives its short-lived access token; hiding it in the interface does not make it inaccessible to the browser owner.

By default, the required budget API is expected at `http://localhost:9090/budget/check`. To use an existing approved budget test system, set `APP_DOWNSTREAM_BASEURL` before launching. **Without a running budget system, approval correctly returns 503 and leaves DRAFT.** Tests supply temporary JDK HttpServer fixtures; the production application never silently approves using a fake fallback.

For manual dev startup, provide `CSS_DB_PASSWORD`, `CSS_JWT_SECRET` (at least 32 random characters), `CSS_REQUESTER_PASSWORD` and `CSS_APPROVER_PASSWORD` (distinct, at least 16 characters). Optional `SPRING_DATASOURCE_URL` and `SPRING_DATASOURCE_USERNAME` override the dev defaults `localhost:5432/css`, user `css`. Run `mvn -q verify`, then `mvn spring-boot:run` in that environment. Use a password manager or masked input rather than literal secret values in shell history.

## Security boundaries

- Spring Security enforces both the HTTP role rule and service-level approval authorization. BCrypt via `DelegatingPasswordEncoder` hashes dev account passwords. Nimbus/Spring Security signs and validates HS256 JWTs, issuer and expiry; tokens live for 15 minutes. There is no custom cryptographic algorithm.
- The existing login limiter bounds attempts by the direct peer. Logout revokes the token in memory. Revocations do not survive restart; the launcher rotates its signing key. This is a single-instance classroom application, not a production identity platform.
- `prod` has no classroom accounts: login intentionally rejects credentials. The lab's prod-container proof is health/exposure; interactive classroom demonstration uses `dev`.
- SQL uses parameters; policy and CHECK/UNIQUE/NOT NULL constraints remain. Both roles may read purchases by UUID, as in the previous lab; per-owner isolation is outside this product's current contract.
- No passwords/signing keys in Java, YAML, Dockerfile, HTML, JS or README. CI generates random test credentials and masks them. `.env*`, keys, logs and build outputs are excluded from relevant build/version-control paths.
- No Authorization header, title, person name, raw remote body or exception stack is logged by the new integration. Unexpected API errors also avoid dumping exceptions that can contain SQL or sensitive input.
- The existing CSP, no-referrer policy and Spring Security response headers remain. The page inserts response text with `textContent`. Bearer authentication is stateless; the API does not authenticate through cookies, so its existing CSRF-disabled configuration is retained. There is no cross-origin CORS allowance.
- Bind published ports to loopback. Runtime environment secrets are still readable by an authorized host/container administrator; environment variables are not a vault. Any future externally accessible deployment requires TLS, a real identity provider, managed secrets and a separate dependency/security review. Lab 6 prohibits that deployment.

Existing older Git commits are not rewritten; any credentials historically used outside disposable testing must be rotated. This change removes fixed current configuration values rather than claiming to erase Git history.

## One correlation ID; logs and metrics

`CorrelationFilter` runs at `HIGHEST_PRECEDENCE`, before Spring Security. It accepts 1–64 ASCII letters, digits, `_`, `.` or `-`; missing, blank, overlong or unsafe input becomes one UUID. The response header, error body, outbound POST and MDC share the same ID. Advice and 401/403/429 handlers only read MDC; they never generate another ID. MDC is removed in `finally`.

The two shipped signals are **logs** and **metrics**. Logging uses `%5p correlationId=%X{correlationId:-}`. For example, the failure line contains `correlationId=purchase-4421 ... downstream unavailable`. Boot's observed `RestClient.Builder` retains in-process client metrics. No metrics endpoint is public.

Only health/info are exposed. A security-chain filter returns 404 for every other `/actuator` path, including `env`, `heapdump` and `metrics`, even without a token; adding a future management endpoint will not accidentally expose it. Health shows no component details.

## Docker: one JRE, one jar, non-root

The multistage Dockerfile copies only the POM and application source explicitly, builds with Maven, and copies only the executable jar into a Temurin 21 JRE. The process runs as user `app` (UID 10001). No secret build argument or environment value is baked into the image. `server.port` is `${PORT:8080}`; leave PORT unset for this lab.

Build:

```powershell
docker build -t purchase-tracker:local .
```

Prepare `CSS_DB_PASSWORD` and `CSS_JWT_SECRET` privately in the current process environment. Do not paste their values into this command or save them in source control. Set the non-secret connection configuration for the existing host database (use its actual port):

```powershell
$env:CSS_DB_URL = 'jdbc:postgresql://host.docker.internal:15432/css'
$env:CSS_DB_USER = 'css'
$env:APP_DOWNSTREAM_BASEURL = 'http://host.docker.internal:9090'
docker run --rm --name purchase-tracker-local -p 127.0.0.1:8080:8080 `
  --read-only --tmpfs /tmp:rw,noexec,nosuid,size=128m `
  --cap-drop ALL --security-opt no-new-privileges:true --pids-limit 128 `
  -e SPRING_PROFILES_ACTIVE=prod `
  -e CSS_DB_URL -e CSS_DB_USER -e CSS_DB_PASSWORD -e CSS_JWT_SECRET `
  -e APP_DOWNSTREAM_BASEURL purchase-tracker:local
```

`-e NAME` inherits the value without putting it in command arguments. On Linux bridge networking also pass `--add-host host.docker.internal:host-gateway`; the host database must accept that bridge connection. To keep a Linux database loopback-only, `bash scripts/verify-container.sh --host-network` uses host networking and maps `host.docker.internal` to 127.0.0.1. This is a Linux alternative; the Windows command above uses Docker Desktop networking.

In a second terminal, the required results are:

```text
GET http://localhost:8080/actuator/health  -> 200 {"status":"UP"}
GET http://localhost:8080/actuator/env    -> 404
GET http://localhost:8080/actuator/heapdump -> 404
GET http://localhost:8080/actuator/metrics -> 404
```

On a fresh database, Flyway applies the unchanged V1 migration. An existing schema from Lab 3 must have a verified Flyway baseline before prod startup; the dev launcher retains Lab 4's baseline behavior. No database lives inside the application image.

## CI and evidence

`.github/workflows/ci.yml` runs on every push and pull request with read-only repository permissions, Java 21 and `mvn -B -ntp verify`. Actions are pinned to verified commit SHAs. It starts a real PostgreSQL 16 service with Docker **after** generating a random password, rather than committing the example password in a pre-step `services` block. The port is loopback-only and containers are removed afterward. No repository secrets are needed for CI.

After verify, the same job builds the image and runs its prod profile locally against that PostgreSQL service, checking non-root user, health 200, and env/heapdump/metrics 404. No image push, deploy job, hook, external host or public application URL exists. A separate Windows job verifies encrypted credential persistence, prompt-free reuse and explicit password reset. Only sanitized counts go into the Actions summary; full authentication responses are not uploaded.

Observed in the development workspace: `mvn -B -ntp verify` passed **130 tests, 0 failures, 0 errors, 0 skipped**, using Java 21 and PostgreSQL 16. The packaged JAR with the prod profile returned health **200 {"status":"UP"}**, and env/heapdump/metrics **404**. Starting without `CSS_JWT_SECRET` failed as intended; the runtime logs contained none of the generated secret values.

**Green GitHub Actions:** [verify run 47370258573](https://github.com/argymakmyrzaliyev-star/purchase-tracker/actions/runs/47370258573), implementation commit `5cbc0cf80f0b835c6761022f45bdfa7ce80e6a42`. The job passed all 130 tests, built the Docker image and verified the running non-root prod container: health 200, env/heapdump/metrics 404. A CI container run is evidence on the runner, **not a claim that Docker was run on your laptop**. Execute the Windows container command before final hand-in. The freeze gate is local container health 200 plus green Actions.

## Tests and retained contracts

```sh
mvn -q verify
```

| Evidence | Test |
| --- | --- |
| Real socket, server waits 1 second, client timeout 200ms, no Spring/PostgreSQL | `HttpBudgetCheckTest.realSocketTimesOutAfter200msAndDoesNotRetry` |
| Immediate 503/429/other statuses; exactly one POST; outbound correlation ID | `HttpBudgetCheckTest.mapsStatusAndAttemptsPostExactlyOnce` |
| Required real HTTP 400/5xx gives API 422/503, committed row remains DRAFT | `BudgetApprovalIntegrationTest.realDownstreamFailureLeavesCommittedRowUnchanged` |
| Two simultaneous approvals plus a later repeat send one budget POST | `BudgetApprovalIntegrationTest.concurrentApprovalsCheckBudgetOnce` |
| 400/401/403/503 correlation, invalid/missing IDs, response/error equality | `PurchaseControllerTest` |
| Health UP, hidden management routes, dev 2s binding, OpenAPI | `DevProfileTest` |
| Original transaction counts, constraints, SQL parameterization, repeated approval | `PurchaseJdbcIntegrationTest` |
| Domain policy/IDs, role restriction, JWT/revocation and login limiter | Existing domain/security/service tests |

The Lab 3 tests rebuild only their isolated `purchase_tracker_lab3_test` schema; run one verification process at a time against the test database. Production data is not the test fixture.

Retained REST: create 201 with Location, validation 400, unknown UUID 404, duplicate business key 409. Missing/invalid bearer token yields 401; REQUESTER approval yields 403. APPROVER can approve DRAFT; an already-APPROVED request now returns 200 idempotently as required by Lab 6. The three statuses remain DRAFT / APPROVED / ORDERED.

| Lab 3 operation | Committed count |
| --- | --- |
| Two duplicate INSERTs inside one transaction (`insertTwice`) | 0 |
| First registration commits, second registration duplicates its key | 1 |

| Policy move | Result |
| --- | --- |
| DRAFT -> APPROVED | Allowed after the required budget check |
| APPROVED -> ORDERED | Allowed by the existing domain policy |
| DRAFT -> ORDERED | Forbidden |
| ORDERED -> DRAFT | Forbidden |

Architecture: `handler -> domain <- persistence`; `client -> domain`. Service transaction boundaries and business rules remain; the HTTP adapter opens sockets and maps failures. The schema and migration are unchanged.

## References

- [Spring RestClient](https://docs.spring.io/spring-framework/reference/integration/rest-clients.html)
- [Spring request factory timeouts](https://docs.spring.io/spring-framework/docs/6.1.x/javadoc-api/org/springframework/http/client/SimpleClientHttpRequestFactory.html)
- [OWASP Secrets Management](https://cheatsheetseries.owasp.org/cheatsheets/Secrets_Management_Cheat_Sheet.html)
- [Microsoft: Export-Clixml credential protection](https://learn.microsoft.com/en-us/powershell/module/microsoft.powershell.utility/export-clixml?view=powershell-5.1)
- [OWASP Logging](https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html)

See `CHANGELOG.md`. After the two freeze gates pass: bug fixes, documentation and defense preparation only.
