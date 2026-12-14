# LedgerFlow · Full refunds and balance reconciliation

## Return a transfer

Sign in as the **recipient** of a completed transfer. Find its transactionId with GET /api/v1/transactions?type=TRANSFER&direction=CREDIT&status=COMPLETED. The URL needs the UUID, not the LF reference. Check refundedBy first.

```http
POST /api/v1/transactions/{transactionId}/refund
Authorization: Bearer <recipient-token>
Idempotency-Key: <new UUID>
```

Leave the request body empty. The server derives the destination and amount from the journal. This demo supports only full returns of wallet transfers. It does not implement partial refunds, merchant disputes, sender recalls, external fund returns or fees.

- 200 returns a REFUND receipt with its own transactionId. Retry the original key for the original result. A changed instruction under an existing key returns 409.
- 404 hides ineligible or inaccessible records. Deposits, failed payments and reversals cannot be refunded.
- 422 ALREADY_REFUNDED means another key already succeeded. A balance decline returns INSUFFICIENT_FUNDS or BALANCE_LIMIT_EXCEEDED. A final decline remains final for that key.
- After a timeout check GET /api/v1/transactions/by-request/{key}. A pending attempt can resume with the same request and key. No background processor runs yet.

The original stays COMPLETED. GET /api/v1/transactions/{id} exposes refundedBy on the original and refundOf on the reversal. Use GET /api/v1/transactions?type=REFUND&status=COMPLETED for successful reversals only. Both sides can read posted entries. A declined attempt is private to the initiator.

## How the write works

1. AttemptRepository.reserveRefund checks credited wallet ownership and copies the original amount with the wallets reversed. Names are historical snapshots.
2. PaymentService.settle locks the attempt and the two wallets in deterministic order. Under PostgreSQL's default READ COMMITTED isolation a waiting second refund sees the first committed return. A unique database constraint on journal.refund_of also prevents duplicate reversals.
3. The V4 trigger checks the exact reversed pair and amount. Both balances, journal, outbox and success state commit together. An outbox exception rolls them all back, leaving the reservation pending.

## Reconcile

GET /api/v1/wallets/me/reconciliation uses your bearer token. It compares the stored balance with journal credits minus debits in one read, assuming zero opening balances. The difference is stored minus ledger. A positive difference of 300 means the wallet shows ₹3 more than the ledger supports.

Run this read-only query in PostgreSQL to inspect all mismatches. No public all-wallet endpoint is exposed.

```sql
SELECT wallet_id, stored_paise, ledger_paise, difference_paise
FROM wallet_reconciliation
WHERE difference_paise <> 0
ORDER BY abs(difference_paise) DESC;
```

An empty result means all current balances agree with the journal. This internal check cannot verify an external bank statement or identify every erroneous payment. Investigate discrepancies before making a correction. Do not rewrite journal history. RefundTest simulates drift only inside a temporary database.

## Demo

Run the Phase 5 collection once in order in Postman Desktop with no environment selected. It creates three sample users. After the earlier history checks, a sender recall is denied. The recipient then returns ₹500. Replay and duplicate checks follow. Expected balances are ₹1,000 and ₹0, both matched. The expected 404 and 422 responses are part of the tests. Keep runtime tokens private.
