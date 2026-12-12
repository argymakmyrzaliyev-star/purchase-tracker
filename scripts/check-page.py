"""Exercise the real page only against the runner's disposable local container."""
import os
import uuid
from playwright.sync_api import sync_playwright, expect

with sync_playwright() as runtime:
    browser = runtime.chromium.launch(channel="chrome", headless=True)
    page = browser.new_page(viewport={"width": 1366, "height": 900})
    errors = []
    page.on("pageerror", lambda error: errors.append(error.name))
    page.goto("http://127.0.0.1:8080/")
    result = page.locator("#result")

    def fits(width):
        page.set_viewport_size({"width": width, "height": 850})
        assert page.evaluate("document.documentElement.scrollWidth <= window.innerWidth"), width

    def login(username, variable):
        page.fill('[name=username]', username)
        page.fill('[name=password]', os.environ[variable])
        page.click("#login button")
        expect(result).to_contain_text("Signed in as " + username)
        expect(page.locator("#expiry")).to_contain_text("15 minutes")
        assert page.evaluate("localStorage.length + sessionStorage.length") == 0

    fits(375)
    fits(1366)
    login("buyer", "CSS_REQUESTER_PASSWORD")
    expect(page.locator("#role")).to_have_text("ROLE_REQUESTER")
    page.fill("[name=businessKey]", "UI-" + str(uuid.uuid4()))
    page.fill("[name=title]", " ")
    page.click("#create button")
    expect(result).to_contain_text("HTTP 400")
    page.fill("[name=title]", "Test monitor")
    page.click("#create button")
    expect(result).to_contain_text("HTTP 201")
    request_id = page.input_value("#request-id")
    assert uuid.UUID(request_id)
    page.click("#create button")
    expect(result).to_contain_text("HTTP 409")
    page.fill("#request-id", str(uuid.uuid4()))
    page.click("#read")
    expect(result).to_contain_text("HTTP 404")
    page.fill("#request-id", request_id)
    page.click("#approve")
    expect(result).to_contain_text("HTTP 403")
    expect(result).to_contain_text("DRAFT / DRAFT")
    expect(result).to_contain_text("Correlation ID")
    fits(375)
    page.click("#logout")
    expect(result).to_contain_text("HTTP 401")
    login("manager", "CSS_APPROVER_PASSWORD")
    expect(page.locator("#role")).to_have_text("ROLE_APPROVER")
    expect(page.locator("#request-id")).to_have_value(request_id)
    page.click("#approve")
    expect(page.locator("#state")).to_have_text("APPROVED")
    page.click("#read")
    expect(page.locator("#operation")).to_have_text("Read request")
    expect(result).to_contain_text("Status: APPROVED")
    fits(375)
    fits(1366)
    assert not errors, errors
    browser.close()
    print("PASS Chrome: responsive layout, two roles, approval and HTTP 200/201/400/401/403/404/409")
