// Node 22+. Without --simulate, only probe the public site and authentication boundary.
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { setTimeout as sleep } from "node:timers/promises";

const [url, mode] = process.argv.slice(2);
const usage = "Usage: node scripts/check-cloud.mjs https://your-app.onrender.com [--simulate]";
assert(url && (!mode || mode === "--simulate") && process.argv.length <= 4, usage);
const site = new URL(url);
assert(!site.username && !site.password && site.pathname === "/" && !site.search && !site.hash, usage);
assert(site.protocol === "https:" || (site.protocol === "http:" &&
  ["127.0.0.1", "localhost"].includes(site.hostname)), usage);

async function request(path, options = {}, expected = 200) {
  const response = await fetch(new URL(path, site), {
    redirect: "error", signal: AbortSignal.timeout(120000), ...options
  });
  assert.equal(response.status, expected, path + " returned " + response.status);
  return response;
}

const api = "/api/v1";
assert.match(await (await request("/")).text(), /Ledger Flow/i,
  "The LedgerFlow page has not loaded. Allow the service to start, then try again.");
await request(api + "/wallets/me", {}, 401);
assert.equal((await (await request("/actuator/health")).json()).status, "UP");
console.log("React page, anonymous access check and Spring health passed.");
if (!mode) process.exit(0);

const credentials = {email: randomUUID() + "@example.org", password: randomUUID()};
const post = (path, data, headers = {}, status = 200) =>
  request(api + path, {method: "POST", headers: {"Content-Type": "application/json", ...headers},
    body: JSON.stringify(data)}, status);
await post("/auth/register", credentials, {}, 201);
const {accessToken} = await (await post("/auth/login", credentials)).json();
assert(accessToken, "Login returned no token");
const headers = {Authorization: "Bearer " + accessToken};
const get = path => request(api + path, {headers});

try {
  const paymentHeaders = {...headers, "Idempotency-Key": randomUUID()};
  const deposit = async () => (await post("/wallets/me/deposits", {amountPaise: 10000}, paymentHeaders)).json();
  const {transactionId} = await deposit();
  assert(transactionId, "Missing transaction ID");
  assert.equal((await deposit()).transactionId, transactionId);
  assert.equal((await (await get("/wallets/me")).json()).balancePaise, 10000);
  console.log("One simulated INR 100 deposit after replay. PostgreSQL balance passed.");

  let cached = true;
  for (const expected of ["MISS", "HIT"]) {
    const receipt = await get("/transactions/" + transactionId + "/entries");
    const observed = receipt.headers.get("x-cache");
    console.log("Receipt cache", observed);
    if (observed !== expected) cached = false;
    assert.equal((await receipt.json()).length, 2);
  }
  if (!cached) {
    console.error("Check Upstash TCP credentials, permissions, TLS and quota.");
    process.exitCode = 1;
  }

  let received = false;
  for (let i = 0; i < 30; i++) {
    const inbox = await (await get("/notifications")).json();
    assert.equal(inbox.delivery, "kafka", "Check the active Spring profiles");
    const matches = inbox.items.filter(n => n.transactionId === transactionId);
    if (matches.length) {
      assert.equal(matches.length, 1);
      received = true;
      break;
    }
    await sleep(2000);
  }
  assert(received, "Notification delayed. Check Aiven power, topic, certificates and Render logs.");
  console.log("Kafka notification received for the same transaction.");
} finally {
  await post("/auth/logout", {}, headers, 204);
}
