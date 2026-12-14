# Phase 8 • Watch Redis save two database reads

The ledger section of a completed receipt shows a debit and a credit. The first lookup uses HistoryService.entries to check the viewer's access and load both entries. Redis stores that pair under a key containing the authenticated user's ID and transaction ID for up to five minutes. A hit avoids both SQL lookups on this endpoint. A new refund has its own ledger entries. The original receipt's current refund status, history list, balances, authentication and payment decisions stay in PostgreSQL.

The main benefit is fewer repeated reads as traffic grows. A cache miss adds work and a small local application may see little speed difference. This example demonstrates the pattern without promising a particular latency improvement.

## 1. Check a miss and a hit

1. Sign into Postman with your existing login request. Use the accessToken as a Bearer token.
2. Make a simulated deposit through Postman using a fresh Idempotency-Key UUID and your usual amountPaise body. Copy the transactionId from the successful response. Avoid opening the receipt in the browser until after the exercise, since the frontend can warm the cache.
3. Send GET http://127.0.0.1:8080/api/v1/transactions/{transactionId}/entries with the UUID replacing the entire placeholder including braces.
4. Look in the response Headers tab. X-Cache should be MISS. Repeat immediately and expect HIT with the same JSON. After five minutes expect MISS again. A request by an unrelated account should return 404 even after caching.
5. To see the keys, run this at the project root.

       docker compose -f compose.redis.yaml exec redis redis-cli --scan --pattern 'lf:v1:entries:*'

## 2. Try rate limiting without 31 manual requests

Stop the backend and temporarily restart it from backend with a lower threshold.

    mvn spring-boot:run "-Dspring-boot.run.profiles=kafka,redis" "-Dspring-boot.run.arguments=--ledgerflow.entries.limit=2"

Wait 60 seconds for any previous counter to expire. Keep the frontend closed for this exercise. Send the same GET three times within one minute. Expect 200, 200, then 429 with code RATE_LIMITED. Retry-After gives the remaining seconds. After waiting, the request succeeds again. Restart without the extra argument to restore the default of 30 requests per user per 60-second window. The window starts with the first request and includes hits and unknown transaction IDs. Only the entries endpoint counts. The atomic Redis script increments and sets expiry together.

## 3. Simulate an outage

From the root run the following while Spring Boot stays running.

    docker compose -f compose.redis.yaml stop redis

Repeat the authorized GET. Expect 200 and X-Cache BYPASS. PostgreSQL handles the read. The Redis rate limit also pauses during outages. Deposits and transfers remain available. Bring Redis back.

    docker compose -f compose.redis.yaml up -d --wait

With persistence disabled, expect a fresh MISS followed by HIT. If the first connection is stale, retry once. If BYPASS persists, check the redis profile, the container and port 6379. Failed or incomplete payments never populate the cache.

## Local learning limits

Use only simulated data on a trusted laptop. The separate Redis container binds to loopback, uses no password, and has a 64 MB eviction target. Counters can disappear on eviction or restart. This best-effort limiter is a learning exercise for read traffic. It provides no fraud protection. For a shared deployment restrict access, authenticate and encrypt Redis connections, separate rate-limit storage from evictable cache data, and choose an explicit outage policy for each endpoint.

## Concurrent refunds

The regression suite exposed a lock conflict when one request inserted a payment attempt while another locked the wallets. PaymentRepository now locks the same ordered wallet rows with FOR NO KEY UPDATE. This serializes balance updates while allowing foreign-key checks that require KEY SHARE. The concurrent refund test runs ten times and checks that one request succeeds, one is declined and both balances reconcile. This change works with or without Redis.
