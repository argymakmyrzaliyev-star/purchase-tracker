#!/usr/bin/env bash
# Local smoke proof; never pushes an image or prints environment contents.
set -euo pipefail
: "${CSS_DB_URL:?Set CSS_DB_URL}"
: "${CSS_DB_USER:?Set CSS_DB_USER}"
: "${CSS_DB_PASSWORD:?Set CSS_DB_PASSWORD}"
: "${CSS_JWT_SECRET:?Set CSS_JWT_SECRET}"
: "${APP_DOWNSTREAM_BASEURL:?Set APP_DOWNSTREAM_BASEURL}"
: "${CSS_REQUESTER_PASSWORD:?Set CSS_REQUESTER_PASSWORD}"
: "${CSS_APPROVER_PASSWORD:?Set CSS_APPROVER_PASSWORD}"
bind_address=0.0.0.0
network=(-p 127.0.0.1:8080:8080 --add-host host.docker.internal:host-gateway)
if [[ "${1:-}" == --host-network ]]; then
  bind_address=127.0.0.1
  network=(--network host --add-host host.docker.internal:127.0.0.1)
fi
trap 'docker rm -f purchase-tracker-smoke >/dev/null 2>&1 || true' EXIT
docker run -d --name purchase-tracker-smoke "${network[@]}" \
  --read-only --tmpfs /tmp:rw,noexec,nosuid,size=128m --cap-drop ALL \
  --security-opt no-new-privileges:true --pids-limit 128 \
  -e SPRING_PROFILES_ACTIVE=prod -e "SERVER_ADDRESS=$bind_address" \
  -e CSS_DB_URL -e CSS_DB_USER -e CSS_DB_PASSWORD -e CSS_JWT_SECRET \
  -e CSS_REQUESTER_PASSWORD -e CSS_APPROVER_PASSWORD -e APP_DOWNSTREAM_BASEURL purchase-tracker:local >/dev/null
[[ "$(docker inspect --format '{{.Config.User}}' purchase-tracker-smoke)" == app ]]
if [[ "${EXERCISE_DISPOSABLE_DB:-}" == "true" ]]; then
  python3 scripts/check-prod.py --exercise-local
  if [[ "${CHECK_PAGE:-}" == "true" ]]; then python3 scripts/check-page.py; fi
  exit 0
fi
python3 - <<'PYTHON'
import json,time,urllib.request,urllib.error
opener=urllib.request.build_opener(urllib.request.ProxyHandler({}))
base='http://127.0.0.1:8080'
for attempt in range(60):
    try:
        with opener.open(base+'/actuator/health', timeout=2) as r:
            if r.status == 200 and json.load(r) == {'status':'UP'}:break
    except (OSError, ValueError):pass
    time.sleep(1)
else:raise SystemExit('Container did not report healthy')
print('GET /actuator/health: 200 {"status":"UP"}')
for path in ('env','heapdump','metrics'):
    try:opener.open(base+'/actuator/'+path,timeout=2)
    except urllib.error.HTTPError as error:
        assert error.code == 404, (path,error.code)
        print('GET /actuator/'+path+': 404')
    else:raise AssertionError(path+' must not be exposed')
PYTHON
