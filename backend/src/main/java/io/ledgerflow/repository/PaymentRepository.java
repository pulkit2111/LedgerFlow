package io.ledgerflow.repository;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentRepository {
    private final JdbcTemplate db;

    public PaymentRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record LockedWallet(UUID id, UUID owner, long balance) {}
    public record Receipt(UUID transactionId, String kind, UUID debitWallet,
                          UUID creditWallet, long amountPaise) {}

    // Both directions of a transfer acquire the same locks in the same order.
    // Balance writes serialize while foreign-key checks can still take KEY SHARE.
    public List<LockedWallet> lock(UUID owner, UUID recipient) {
        return db.query("""
                SELECT id, owner_id, balance_paise FROM wallets
                WHERE owner_id = ? OR id = CAST(? AS uuid)
                ORDER BY id FOR NO KEY UPDATE
                """, (r, i) -> new LockedWallet(r.getObject(1, UUID.class),
                r.getObject(2, UUID.class), r.getLong(3)), owner, recipient);
    }

    public void post(UUID owner, UUID key, Receipt payment, UUID refundOf) {
        db.update("""
                INSERT INTO journal(id, owner_id, request_key, kind, debit_wallet,
                                    credit_wallet, amount_paise, refund_of)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, payment.transactionId(), owner, key, payment.kind(), payment.debitWallet(),
                payment.creditWallet(), payment.amountPaise(), refundOf);
        if (payment.debitWallet() != null) {
            adjust(payment.debitWallet(), -payment.amountPaise());
        }
        adjust(payment.creditWallet(), payment.amountPaise());
        db.update("INSERT INTO payment_outbox(transaction_id) VALUES (?)", payment.transactionId());
    }

    private void adjust(UUID wallet, long delta) {
        int rows = db.update("UPDATE wallets SET balance_paise = balance_paise + ? WHERE id = ?",
                delta, wallet);
        if (rows != 1) throw new IllegalStateException("Missing locked wallet");
    }
}
