# LedgerFlow

[**Open the live demo**](https://ledgerflow-exkm.onrender.com/) · [Run locally](#run-locally) · [Payment logic](backend/src/main/java/io/ledgerflow/service/PaymentService.java) · [Deployment guide](docs/Demo-Hosting.md)

LedgerFlow is a **simulated INR wallet**. Send money by handle, inspect both sides of a payment and reconcile your balance against a double-entry ledger.

Built with **Java 21, Spring Boot, PostgreSQL, Apache Kafka, Redis, React and TypeScript**.

## Try a transfer and refund

Use fictional email addresses and unique test passwords of at least 12 characters.

1. Create two accounts, one in a regular window and one in a private window. Set each display name and permanent handle under **Account**.
2. In the sender's wallet, select **Add test funds** and deposit ₹1,000.
3. Choose **Send money**, enter the recipient's `@handle` and ₹250, then verify the recipient's name before confirming.
4. As the recipient, open the alert or find the transfer in **Activity**. Select **Review full refund** and confirm.

| After each step | Sender | Recipient |
| --- | ---: | ---: |
| Deposit | ₹1,000 | ₹0 |
| Transfer | ₹750 | ₹250 |
| Full refund | ₹1,000 | ₹0 |

**Account → Wallet reconciliation** should show a **₹0** difference for both wallets. Only the recipient can refund a transfer, once and in full. The original and refund receipts link to each other.

## Wallet features

- **Dashboard** — View balances in figures and words, recent payments and quick transfers on mobile or desktop.
- **Activity** — Search by reference or filter by date, amount, type, direction and status. Receipts show ledger entries or failure reasons.
- **Notifications** — Track unread payments. Opening an alert marks it as read and displays the receipt.
- **Transfer limits** — Track usage and risk flags for large or rapid transfers. Defaults allow ₹1,00,000 daily (reset at midnight IST) and five transfers per rolling minute.
- **Sessions** — Stay signed in across reloads. Spring Security uses short-lived JWTs, rotating refresh tokens in HttpOnly cookies and server-side revocation on sign-out.

## How payments stay consistent

| Mechanism | What it does |
| --- | --- |
| Double-entry accounting | The append-only journal records equal debits and credits in integer paise. Refunds add a reversing entry. |
| Safe retries | Retrying with the same `Idempotency-Key` resumes a payment or returns its result. Changing the payment details returns HTTP 409. |
| Concurrent transfers | PostgreSQL locks wallets in a consistent order before checking funds and limits to prevent double spending. |
| Transactional outbox | Balances, journal entry, status and event commit together. Kafka outages delay alerts while the publisher retries. The consumer filters duplicates. |
| Receipt caching | Redis caches ledger entries per user and rate-limits reads. If Redis is unavailable, PostgreSQL serves authorized reads directly. |

## Run locally

The [local stack](compose.full.yaml) requires Git, Node.js 24 and Docker with Compose v2. No cloud accounts are needed.

```sh
git clone https://github.com/pulkit2111/LedgerFlow.git
cd LedgerFlow
node scripts/init-env.mjs
docker compose -f compose.full.yaml up -d --build --wait --wait-timeout 300
```

Keep the generated `.env` private. Existing credentials are preserved. Flyway applies migrations at startup.

[Wallet](http://127.0.0.1:5173) · [API health](http://127.0.0.1:9091/actuator/health) · [Grafana dashboard](http://127.0.0.1:3000) · [Prometheus targets](http://127.0.0.1:9090/targets)

The REST API runs at `http://127.0.0.1:8080/api/v1`. Grafana tracks payment outcomes, API latency and JVM metrics.

- **Read-only check** — `node scripts/smoke.mjs`
- **Stop and retain data** — `docker compose -f compose.full.yaml stop`

## Testing and deployment

[GitHub Actions](.github/workflows/ledgerflow.yml) runs backend and frontend tests, a production build and a full-stack smoke test. Two [concurrency tests](backend/src/test/java/io/ledgerflow/PaymentTest.java) check how the wallet handles simultaneous requests.

- Five simultaneous deposit requests with the same key credit the wallet once.
- When two ₹800 transfers compete for a ₹1,000 balance, only one succeeds.

The [live demo](https://ledgerflow-exkm.onrender.com/) runs React and Spring Boot in one Docker container on Render with Neon PostgreSQL, Upstash Redis and Aiven for Apache Kafka.
