## Rating 2
- REST: retained POST/GET, 201, 400, 404 and 409 with the same purchase schema.
- Security: login, REQUESTER/APPROVER, 401/403, BCrypt, short-lived JWT and logout revocation.
- Config: dev/prod, required runtime secrets, health/info only, PORT default 8080.
- Integration: required budget check before DRAFT -> APPROVED, 503/422 with rollback, no POST retry.
- Concurrency: PostgreSQL row lock and idempotent repeated approval; no duplicate budget call after approval.
- Observability: one correlation id through response, error, outbound request and sanitized logs; in-process metrics.
- Delivery: non-root multistage Dockerfile; GitHub Actions verify and runner-local container smoke passed (health 200; env/heapdump/metrics 404).
- Verification/freeze gate: see README for observed results; laptop Docker proof is required before final hand-in.
- Frozen: bug fixes only until the defense, effective after local container health is 200 and Actions verify is green.
