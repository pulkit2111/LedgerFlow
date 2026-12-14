package io.ledgerflow.repository;

import io.ledgerflow.exception.ApiProblem;
import io.ledgerflow.exception.PaymentDeclined.Reason;
import io.ledgerflow.repository.PaymentRepository.Receipt;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AttemptRepository {
    private final JdbcTemplate db;

    public AttemptRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Attempt(Receipt receipt, String status, String failure, UUID refundOf) {}

    public void reserve(UUID owner, UUID key, UUID recipient, long amount) {
        // The source comes exclusively from the authenticated subject. Store names at request time.
        int rows = db.update("""
                INSERT INTO payment_attempts
                    (id,owner_id,request_key,kind,debit_wallet,credit_wallet,debit_name,credit_name,amount_paise)
                SELECT ?,a.id,?,CASE WHEN w.id=t.id THEN 'DEPOSIT' ELSE 'TRANSFER' END,
                       nullif(w.id,t.id), t.id,
                       CASE WHEN w.id=t.id THEN 'Simulated cash'
                            ELSE coalesce(a.display_name,'Wallet •• ' || right(w.id::text,4)) END,
                       coalesce(b.display_name,'Wallet •• ' || right(t.id::text,4)), ?
                FROM wallets w JOIN accounts a ON a.id=w.owner_id
                JOIN wallets t ON t.id=coalesce(CAST(? AS uuid), w.id)
                JOIN accounts b ON b.id=t.owner_id
                WHERE w.owner_id=? AND w.id IS DISTINCT FROM CAST(? AS uuid)
                ON CONFLICT (owner_id, request_key) DO NOTHING
                """, UUID.randomUUID(), key, amount, recipient, owner, recipient);
        if (rows == 0 && !exists(owner, key)) {
            if (recipient != null && Boolean.TRUE.equals(db.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM wallets WHERE owner_id=? AND id=?)",
                    Boolean.class, owner, recipient))) {
                throw ApiProblem.invalid("Choose another wallet");
            }
            throw new ApiProblem(HttpStatus.NOT_FOUND, "WALLET_NOT_FOUND", "Wallet not found");
        }
    }

    public void reserveRefund(UUID owner, UUID key, UUID original) {
        // Only the credited wallet owner may initiate the return. No client-supplied amount or destination.
        int inserted = db.update("""
                INSERT INTO payment_attempts
                    (id,owner_id,request_key,kind,debit_wallet,credit_wallet,debit_name,credit_name,amount_paise,refund_of)
                SELECT ?,w.owner_id,?,'REFUND',j.credit_wallet,j.debit_wallet,p.credit_name,p.debit_name,j.amount_paise,j.id
                FROM journal j JOIN wallets w ON w.id=j.credit_wallet
                JOIN payment_attempts p ON p.journal_id=j.id
                WHERE j.id=? AND j.kind='TRANSFER' AND w.owner_id=?
                ON CONFLICT (owner_id,request_key) DO NOTHING
                """, UUID.randomUUID(),key,original,owner);
        if (inserted == 0 && !exists(owner,key)) throw ApiProblem.missing();
    }

    public boolean refunded(UUID original) {
        return Boolean.TRUE.equals(db.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM journal WHERE refund_of=?)", Boolean.class,original));
    }

    private boolean exists(UUID owner, UUID key) {
        return Boolean.TRUE.equals(db.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM payment_attempts WHERE owner_id=? AND request_key=?)",
                Boolean.class, owner, key));
    }

    public Attempt lock(UUID owner, UUID key) {
        return db.queryForObject("""
                SELECT id,kind,debit_wallet,credit_wallet,amount_paise,status,failure_code,refund_of
                FROM payment_attempts WHERE owner_id=? AND request_key=? FOR UPDATE
                """, (r,i) -> new Attempt(new Receipt(r.getObject(1, UUID.class), r.getString(2),
                        r.getObject(3, UUID.class), r.getObject(4, UUID.class), r.getLong(5)),
                        r.getString(6),r.getString(7),r.getObject(8,UUID.class)), owner, key);
    }

    public void finish(UUID id, Reason decline) {
        int changed = db.update("""
                UPDATE payment_attempts SET status=?, journal_id=?, failure_code=?, resolved_at=clock_timestamp()
                WHERE id=? AND status='PENDING'
                """, decline == null ? "COMPLETED" : "FAILED", decline == null ? id : null,
                decline == null ? null : decline.name(), id);
        if (changed != 1) throw new IllegalStateException("Expected one pending attempt");
    }
}
