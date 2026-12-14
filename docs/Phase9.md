# Phase 9 • Transfer checks

## Try a payment

Use two test users with payment handles. Start with a sender who has made no transfers today.

1. Add ₹1,50,000 in test funds by typing 150000. Type digits and an optional decimal point with up to two decimals. Check the gold amount text on the form, review and receipt.
2. Send 25400.51 to the other handle. Look for “Twenty-five thousand four hundred rupees and fifty-one paise only”. The numeric value in paise remains the payment instruction.
3. Open Account and scroll to Transfer limits. The dashboard shows ₹74,599.49 remaining, a 40/100 flag and a link to the original receipt. Select the row to inspect it.
4. Try sending 75000 while you still have sufficient wallet funds. Expect a daily-limit decline. Confirm the balance is unchanged. Check Activity and your own risk panel for the blocked transfer.
5. After waiting a minute, send five small transfers and attempt a sixth within 60 seconds. The sixth should be blocked. Wait a full minute and submit a new request to try again. Reusing a declined request key replays the original outcome.

## Rule choices

These are adjustable examples for a simulation. The score describes which rules matched. It is not a probability of fraud. No external fraud service or machine learning model is used.

| Rule | Effect |
| --- | --- |
| Amount at least ₹25,000 | Add 40 points |
| Two or more successful transfers in the preceding 60 seconds | Add 30 points |
| New transfer would exceed ₹1,00,000 since midnight in Asia/Kolkata | Block and set score to 100 |
| Five or more completed outgoing transfers in the preceding 60 seconds | Block and set score to 100 |

Flags alone allow the payment. A hard limit overrides the score. The daily reason takes precedence if both limits apply. Limits use completed outgoing transfers including existing Phase 8 activity. Refunds do not restore allowance. Deposits, refunds, incoming payments and failed attempts do not consume limits. The rolling minute crosses midnight. Only new outgoing transfers reaching the risk check generate assessments. Insufficient funds and balance overflow checks happen first.

The Spring service checks PostgreSQL after locking both wallets. Simultaneous transfers from the same wallet share one allowance. Assessments and terminal outcomes commit together. Declined transfers have no ledger posting or success notification. Previously completed or declined request keys bypass scoring. Redis and Kafka are independent of the limits.

## API

GET http://127.0.0.1:8080/api/v1/risk/me with a Bearer token returns your own limits, daily and rolling usage, and up to ten recent flags. Account refreshes about every 15 seconds while visible. POST /api/v1/transfers retains the existing body and Idempotency-Key header. Business declines return HTTP 422 with DAILY_TRANSFER_LIMIT or TRANSFER_FREQUENCY_LIMIT. Use a fresh UUID for a new instruction.

## Optional configuration

Default Spring properties are listed below. To change them, add the desired properties in backend/src/main/resources/application.properties and restart Spring. Values are positive integers. The two amount settings use paise. Keep defaults for the bundled regression tests.

    ledgerflow.risk.daily-paise=10000000
    ledgerflow.risk.large-paise=2500000
    ledgerflow.risk.per-minute=5

The backend migration is V6__transfer_risk.sql. Do not edit a migration that has already run. The dashboard is private to the signed-in sender. It is not a platform-wide administrative console.
