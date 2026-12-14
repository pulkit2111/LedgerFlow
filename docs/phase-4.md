# Transaction history and receipts

All routes below are relative to `/api/v1` and require a Bearer token. Existing registration, login, wallet, deposit and transfer routes stay available.

| Method | Route | Result |
|---|---|---|
| GET | /accounts/me/profile | Own wallet ID, display name and handle. New profiles can have null fields. |
| PUT | /accounts/me/profile | Set the name and claim a handle. Send both on each update. |
| GET | /recipients/resolve?handle=priya_12 | Exact handle lookup, excluding yourself. Returns the public profile only. |
| GET | /transactions | Activity page, most recently requested first. |
| GET | /transactions/{id} | A receipt using the transaction UUID. |
| GET | /transactions/{id}/entries | Ordered debit and credit, or an empty list for an unposted attempt. |
| GET | /transactions/by-request/{key} | Initiator-only status by original UUID idempotency key. |

## Example

1. Sign in as Priya. PUT `/accounts/me/profile` with `{"displayName":"Priya Nair","handle":"priya_12"}`.
2. Sign in as the sender. GET `/recipients/resolve?handle=priya_12` and check the displayed identity. Use the returned walletId as recipientWalletId in POST `/transfers`. Send a new UUID Idempotency-Key and a positive whole amountPaise. ₹500 is 50000.
3. Use the receipt's transactionId to read details. On both sides of a completed transfer, the reference is identical. Only the direction and counterparty perspective change.
4. GET `/transactions?page=0&size=5` for the overview. Use `/transactions?status=FAILED` to find your own declines.

A handle has 3–30 ASCII letters, digits or underscores and starts with a letter. Case is normalized to lowercase. Handles stay fixed so a saved handle cannot silently change owners. The display name can change. Historical labels are snapshots, including masked wallet labels for pre-upgrade records. Profile setup is optional. Display names are user-entered and not verified identities. Lookup exposes neither email nor balance. Add rate limiting before public deployment.

## Filters

| Parameter | Values |
|---|---|
| page, size | Zero-based page, default 0. Size 1–100, default 20. |
| from, to | Inclusive YYYY-MM-DD calendar dates in Asia/Kolkata, applied to request time. |
| minAmountPaise, maxAmountPaise | Inclusive, nonnegative whole paise. |
| type | DEPOSIT or TRANSFER |
| status | PENDING, COMPLETED or FAILED |
| direction | DEBIT or CREDIT from the viewer's perspective |
| reference | Exact display reference, for example LF-10001 |

The page includes content, page, size, totalElements and totalPages. Rows contain transactionId, reference, type, direction, senderName, recipientName, counterpartyName, amountPaise, currency, status, failureCode, createdAt and resolvedAt. The UUID remains the URL identifier. LF numbers can have gaps. Dates use an explicit offset. Results sort by createdAt and reference number, both descending. The count and page use one PostgreSQL snapshot per request. Refresh the first page if new activity arrives between page requests.

## Money and visibility

| Outcome | Who sees the record | Money moved | Retry behavior |
|---|---|---|---|
| PENDING | Initiator | No posted movement | Retry the original POST with the exact same key and body to resume. |
| COMPLETED | Initiator and actual recipient | Once | Same request returns the original receipt. |
| FAILED | Initiator | No | Same request repeats the recorded decline. Start a new instruction with a new key if the user wants to try again. |

A valid payment request has a separate reservation. Only a completed request links to the immutable journal. A deposit credits the owner's wallet and debits simulated cash. A transfer leaves the sender as DEBIT and the recipient as CREDIT. A failed DEBIT is an intended direction only. Never add failed or pending amounts into balances.

The V3 migration backfills successful V2 rows using their original IDs and keys. Prior failed requests were never stored and cannot be recovered. Authentication errors, invalid amounts, invalid recipients and malformed payloads do not create attempts. Existing successful payments cannot be duplicated by retrying with the same key after migration.

The application commits PENDING first, then locks this attempt and the wallets in a consistent order. Settlement commits an all-or-nothing financial posting or a business decline. A posting exception such as an outbox insert failure leaves the reservation PENDING. There is no automatic worker yet. Repeating the identical authorized request can settle it. PENDING does not reserve funds. Do not issue a new key automatically on a timeout. The by-request route can return 404 if the first request has not yet reserved anything. A retry with the same key is safe. Persist unresolved keys with their request payloads on the client and keep them private.

For operations, the following read identifies older pending items for review. Do not mark them completed manually.

```sql
SELECT id, reference_no, created_at
FROM payment_attempts
WHERE status='PENDING' AND created_at < now() - interval '5 minutes'
ORDER BY created_at;
```

## Error handling

| HTTP | Meaning |
|---|---|
| 400 | Invalid request, bad date or amount range, self-transfer or invalid UUID. |
| 401 | Absent, invalid or expired authentication. |
| 404 | Missing or inaccessible receipt, or unknown recipient. |
| 409 | Changed payment under an existing key, duplicate handle or attempted handle change. |
| 422 | INSUFFICIENT_FUNDS or BALANCE_LIMIT_EXCEEDED. |

Payment and history business errors provide status, code and message. Authentication failures are handled by Spring Security. Internal errors do not guarantee a JSON message. Refresh by key after an ambiguous outcome.

## Frontend motion

Keep the approved serif typography, midnight background and muted gold. For a new successful transfer, draw a gold outgoing arrow inside a tracing ring. For a deposit, lower the arrow into a tray. Finish both with a mint check, reveal the final amount and then the balanced entries. Announce the amount and status to assistive technology. Honor reduced motion with an immediate static receipt.

Play once per new transactionId after the POST succeeds or a pending attempt resolves to COMPLETED. Keep a deduplication set per user. Opening history and replaying an already confirmed receipt should stay still. Pending uses a neutral processing label. A decline shows its reason without a success animation. Use the actual amount and labels. Do not fabricate intermediate timing events. The backend still supports one INR wallet per user. The standalone visual prototype uses sample accounts and an illustrative timeline.
