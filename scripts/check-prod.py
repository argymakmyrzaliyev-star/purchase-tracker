"""Non-destructive public probes. With --exercise-local, use the disposable CI database."""
import json
import os
import sys
import time
import urllib.error
import urllib.request
import uuid

local = sys.argv[1:] == ["--exercise-local"]
base = "http://127.0.0.1:8080" if local else os.environ["PUBLIC_APP_URL"].rstrip("/")
revision = "local" if local else os.environ.get("GITHUB_SHA")
if not local and not base.startswith("https://"):
    sys.exit("PUBLIC_APP_URL must use HTTPS")


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


client = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())


def call(path, status=200, payload=None, token=None, html=False):
    cid = str(uuid.uuid4())
    headers = {"X-Correlation-Id": cid}
    if token:
        headers["Authorization"] = "Bearer " + token
    body = None
    if payload is not None:
        headers["Content-Type"] = "application/json"
        body = json.dumps(payload).encode()
    req = urllib.request.Request(base + path, body, headers)
    try:
        response = client.open(req, timeout=8)
    except urllib.error.HTTPError as error:
        response = error
    with response:
        assert response.status == status, f"{path} returned {response.status}, expected {status}"
        if html:
            return response.read().decode()
        assert response.headers.get("X-Correlation-Id") == cid, path
        data = json.load(response)
        if status >= 400:
            assert data["correlationId"] == cid and set(data) == {"code", "message", "correlationId"}
        return data


deadline = time.monotonic() + (140 if local else 900)
while time.monotonic() < deadline:
    try:
        assert call("/actuator/health").get("status") == "UP"
        if revision:
            assert call("/actuator/info")["app"]["revision"] == revision
        break
    except (OSError, AssertionError, ValueError, KeyError):
        time.sleep(2 if local else 10)
else:
    sys.exit("Timed out waiting for health UP and the expected revision")

for hidden in ("env", "heapdump", "metrics", "shutdown", "beans"):
    call("/actuator/" + hidden, 404)
assert "Purchase Tracker" in call("/", html=True)
print("PASS health, revision, hidden endpoints and frontend")
if not local:
    sys.exit(0)


def login(name, key, role):
    result = call("/api/v1/auth/login", payload={"username": name, "password": os.environ[key]})
    assert result["tokenType"] == "Bearer" and result["expiresIn"] == 900
    token = result["accessToken"]
    assert call("/api/me", token=token) == {"username": name, "authorities": ["ROLE_" + role]}
    return token


junior = login("buyer", "CSS_REQUESTER_PASSWORD", "REQUESTER")
api = "/api/v1/purchase-requests"
payload = {"businessKey": "CI-" + str(uuid.uuid4()), "title": "Synthetic CI request"}
assert call(api, 400, dict(payload, title=" "), junior)["code"] == "VALIDATION"
assert call(api + "/" + str(uuid.uuid4()), 404, token=junior)["code"] == "NOT_FOUND"
draft = call(api, 201, payload, junior)
assert draft["status"] == "DRAFT"
item = api + "/" + draft["id"]
assert call(api, 409, payload, junior)["code"] == "DUPLICATE"
assert call(item + "/approve", 403, {}, junior)["code"] == "FORBIDDEN"
assert call(item, token=junior) == draft
call("/api/v1/auth/logout", payload={}, token=junior)
assert call("/api/me", 401, token=junior)["code"] == "UNAUTHENTICATED"
senior = login("manager", "CSS_APPROVER_PASSWORD", "APPROVER")
assert call(item + "/approve", 200, {}, senior)["status"] == "APPROVED"
assert call(item, token=senior)["status"] == "APPROVED"
print("PASS prod login, duplicate, forbidden approval, logout and persisted approval")
