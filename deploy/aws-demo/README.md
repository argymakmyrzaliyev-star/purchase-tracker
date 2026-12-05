# Private AWS demonstration (not Lab 6 submission)
The course forbids deployment and new services in the lab hand-in. Keep lab-6 unchanged.
Use only synthetic records. This branch runs the existing classroom dev login inside a container on EC2; it is NOT a production service.

WireMock is explicitly a test double, not an actual budget system. It returns 204 for a syntactically valid purchase UUID and correlation ID. It neither calculates money nor reserves funds. There is no silent fallback in the application. The actual approved budget API is not available in this repository.

## EC2
Ubuntu 24.04 LTS x86_64, t3.medium (4 GiB RAM), 20 GiB encrypted gp3; SSH 22 from your IP only. No inbound 80/443/8080/5432. Require IMDSv2, hop limit 1. No instance IAM role needed. Use standard CPU credits to avoid surplus charges (builds can be throttled). Enable billing alerts; stopping does not delete EBS or snapshots.

Install Docker Engine and Compose plugin from https://docs.docker.com/engine/install/ubuntu/ . Use sudo rather than granting Docker group membership. Clone this branch, then run from repo root:

```sh
bash deploy/aws-demo/init-secrets.sh
sudo docker compose --env-file "$HOME/.config/purchase-tracker/aws-demo.env" -f compose.aws-demo.yaml up -d --build
sudo docker compose --env-file "$HOME/.config/purchase-tracker/aws-demo.env" -f compose.aws-demo.yaml ps
curl --fail --retry 20 --retry-all-errors --retry-delay 3 http://127.0.0.1:8080/actuator/health
for path in env heapdump metrics; do
  curl -s -o /dev/null -w "$path %{http_code}\n" "http://127.0.0.1:8080/actuator/$path"
done
```

Access using SSH local port forwarding from your computer:
```sh
ssh -i /path/to/key.pem -N -o ExitOnForwardFailure=yes -L 127.0.0.1:8080:127.0.0.1:8080 ubuntu@EC2_PUBLIC_IP
```
Open http://127.0.0.1:8080/ in your browser. Verify the SSH host fingerprint on first connection. If local 8080 is taken, use 18080 on the left of -L and in your browser.

To retrieve demo account credentials locally on the SSH session (do not share output):
```sh
grep -E '^CSS_(REQUESTER|APPROVER)_PASSWORD=' "$HOME/.config/purchase-tracker/aws-demo.env"
```
Usernames requester and approver. The database password must remain unchanged for the existing volume. Environment variables are visible to authorized host/container administrators. For real public use, require a separate production identity system, TLS, secret management, hardened networking, vulnerability review and an actual budget API. JWT key is persisted across starts here; existing in-memory logout revocations do not survive restart.

## Check failure behavior
Create a synthetic purchase as requester. Stop budget-demo using the same compose flags, then attempt approval as approver: expected 503 and DRAFT. Start budget-demo again; approve the same UUID: expected 200 and APPROVED. Repeat: expected 200 without a second outbound request. These are intended verification steps, not a claim of an executed EC2 test.

## Stop
Use the same compose flags with stop or down (without -v). Named PostgreSQL volume survives. Do not use down -v unless deliberately deleting demo records. Stop EC2 in AWS when not needed; terminate and remove remaining billable resources only if you no longer need them. A new EC2 starts with an empty database, not your laptop's existing rows.
