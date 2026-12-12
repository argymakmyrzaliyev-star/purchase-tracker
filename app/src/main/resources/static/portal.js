"use strict";
const element = id => document.getElementById(id);
const purchases = "/api/v1/purchase-requests";
let token = null;
let expiryTimer;
let operation = "";

function selection(item) {
  element("key").textContent = item ? item.businessKey : "No request selected";
  element("item-title").textContent = item ? item.title : "Create or read a request";
  element("state").hidden = !item;
  element("state").textContent = item?.status || "";
  element("state").dataset.value = item?.status || "";
}

function showResult(text, error = false) {
  element("response").hidden = false;
  element("response").dataset.kind = error ? "error" : "success";
  element("operation").textContent = operation;
  element("result").textContent = text;
}

element("request-id").addEventListener("input", () => selection(null));
element("copy").addEventListener("click", async () => {
  const field = element("request-id");
  if (!field.value.trim()) { field.focus(); return; }
  try {
    await navigator.clipboard.writeText(field.value.trim());
    element("copy").textContent = "Copied";
    setTimeout(() => { element("copy").textContent = "Copy"; }, 1600);
  } catch {
    field.select();
    element("copy").textContent = "Ctrl+C";
  }
});

function clearSession() {
  clearTimeout(expiryTimer);
  token = null;
  selection(null);
  element("create").reset();
  element("welcome").hidden = false;
  element("desk").hidden = true;
  element("session").hidden = false;
  element("identity").hidden = true;
  element("login").hidden = false;
  element("session").textContent = "Signed out";
}

async function call(path, method = "GET", data) {
  const headers = { "X-Correlation-Id": crypto.randomUUID() };
  if (token) headers.Authorization = "Bearer " + token;
  if (data) headers["Content-Type"] = "application/json";
  const response = await fetch(path, { method, headers, body: data ? JSON.stringify(data) : undefined, cache: "no-store" });
  const body = await response.json();
  if (response.status === 401) clearSession();
  return { status: response.status, ok: response.ok, body, cid: headers["X-Correlation-Id"] };
}

function display(reply, message = "") {
  const {status, body} = reply;
  const lines = ["HTTP " + status];
  if (body.code) lines.push(body.code + " · " + body.message, "Correlation ID: " + body.correlationId);
  if (body.businessKey) lines.push(body.businessKey + " · " + body.title, "Status: " + body.status);
  if (message) lines.push(message);
  if (reply.ok && body.businessKey && token) selection(body);
  if (reply.ok && reply.cid) lines.push("Correlation ID: " + reply.cid);
  showResult(lines.join("\n"), !reply.ok);
}

// Serialize actions so that a late response cannot restore a signed-out session.
let busy = false;
function bind(id, eventName, action) {
  element(id).addEventListener(eventName, async event => {
    event.preventDefault();
    if (busy) return;
    busy = true;
    operation = ({login:"Sign in", logout:"Sign out", approve:"Approval", create:"Create draft", read:"Read request"})[id];
    element("request-id").readOnly = true;
    for (const button of document.querySelectorAll("button")) button.disabled = true;
    try { await action(); }
    catch { showResult("Could not reach the server. Check your connection and try again.", true); }
    finally {
      busy = false;
      element("request-id").readOnly = false;
      for (const button of document.querySelectorAll("button")) button.disabled = false;
    }
  });
}

bind("login", "submit", async () => {
  clearSession();
  const form = element("login");
  const credentials = Object.fromEntries(new FormData(form));
  form.elements.password.value = "";
  const login = await call("/api/v1/auth/login", "POST", credentials);
  if (!login.ok) return display(login);
  token = login.body.accessToken;
  let me;
  try { me = await call("/api/me"); }
  catch (error) { clearSession(); throw error; }
  if (!me.ok) { clearSession(); return display(me); }
  element("login").hidden = true;
  element("welcome").hidden = true;
  element("session").hidden = true;
  element("desk").hidden = false;
  element("identity").hidden = false;
  element("who").textContent = me.body.username;
  element("role").textContent = me.body.authorities.join(", ");
  element("session").textContent = "Signed in · " + me.body.username;
  element("expiry").textContent = "Session length: " + login.body.expiresIn / 60 + " minutes";
  expiryTimer = setTimeout(() => {
    clearSession();
    operation = "Session";
    showResult("Session expired. Sign in again.", true);
  }, login.body.expiresIn * 1000);
  display(me, "Signed in as " + me.body.username);
});

bind("create", "submit", async () => {
  const reply = await call(purchases, "POST", Object.fromEntries(new FormData(element("create"))));
  if (reply.ok) element("request-id").value = reply.body.id;
  display(reply);
});

function requestPath() {
  const id = element("request-id").value.trim();
  if (!id) { showResult("Create a draft or enter a request UUID.", true); return null; }
  if (id === "." || id === "..") { showResult("Enter a valid request UUID.", true); return null; }
  return purchases + "/" + encodeURIComponent(id);
}

bind("read", "click", async () => {
  const path = requestPath();
  if (path) display(await call(path));
});

bind("approve", "click", async () => {
  const path = requestPath();
  if (!path) return;
  const before = await call(path);
  if (!before.ok) return display(before);
  if (token) selection(before.body);
  const reply = await call(path + "/approve", "POST");
  if (reply.status === 403) {
    const after = await call(path);
    if (after.ok && token) selection(after.body);
    const comparison = after.ok ? "Status before / after: " + before.body.status + " / " + after.body.status
                                : "Could not re-read the status.";
    return display(reply, comparison);
  }
  display(reply);
});

bind("logout", "click", async () => {
  let reply;
  try {
    reply = await call("/api/v1/auth/logout", "POST");
  } finally {
    clearSession();
  }
  if (!reply.ok) return display(reply, "Signed out locally. Server revocation was not confirmed.");
  display(await call("/api/me"), "Signed out.");
});
