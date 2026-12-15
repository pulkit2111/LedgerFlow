// Disposable test data only. The default probe performs no writes.
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { setTimeout as sleep } from "node:timers/promises";

const web = "http://127.0.0.1:5173";
const base = web + "/api/v1";
async function request(url, options = {}, status = 200) {
  const res = await fetch(url, {signal: AbortSignal.timeout(8000), ...options});
  assert.equal(res.status, status, url + " returned " + res.status);
  return res;
}
async function eventually(test, label) {
  for (let i=0; i<30; i++) {
    if (await test()) return;
    await sleep(2000);
  }
  throw Error(label + " did not become ready");
}
assert.match(await (await request(web)).text(), /Ledger Flow/);
await request(base + "/wallets/me", {}, 401);
assert.equal((await (await request("http://127.0.0.1:9091/actuator/health")).json()).status,"UP");
await request("http://127.0.0.1:3000/api/dashboards/uid/ledgerflow-overview");
await eventually(async () => {
  const query = encodeURIComponent('up{job="ledgerflow"}');
  const res = await request("http://127.0.0.1:9090/api/v1/query?query=" + query);
  return (await res.json()).data.result.some(item => item.value[1] === "1");
}, "Prometheus target");
console.log("Web, API authentication, health, Grafana and Prometheus passed.");

if (process.argv.includes("--simulate")) {
  const credentials = {email:randomUUID()+"@example.org", password:randomUUID()};
  const post = (path, data, headers={}, status=200) => request(base+path, {
    method:"POST", headers:{"Content-Type":"application/json", ...headers},
    body:JSON.stringify(data)
  },status);
  await post("/auth/register", credentials, {}, 201);
  const token = (await (await post("/auth/login", credentials)).json()).accessToken;
  const headers = {Authorization:"Bearer "+token};
  const payHeaders = {...headers, "Idempotency-Key":randomUUID()};
  const deposit = async () => (await post("/wallets/me/deposits",{amountPaise:12345},payHeaders)).json();
  const {transactionId} = await deposit();
  assert.ok(transactionId);
  assert.equal((await deposit()).transactionId, transactionId);
  const get = path => request(base+path,{headers});
  assert.equal((await (await get("/wallets/me")).json()).balancePaise,12345);
  for(const expected of ["MISS","HIT"]) {
    const resp = await get("/transactions/"+transactionId+"/entries");
    assert.equal(resp.headers.get("x-cache"),expected);
    assert.equal((await resp.json()).length,2);
  }
  await eventually(async () => {
    const {items} = await (await get("/notifications")).json();
    return items.length===1 && items[0].transactionId===transactionId;
  }, "Kafka notification");
  console.log("Deposit, replay, ledger, Redis and Kafka passed.");
}
