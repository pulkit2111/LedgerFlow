package io.ledgerflow.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class NotificationRepository {
    private final JdbcTemplate db;

    public NotificationRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Notice(UUID transactionId, String reference, String type, String direction,
                         String counterparty, long amountPaise, OffsetDateTime createdAt, boolean unread) {}

    public List<UUID> pending() {
        // Re-drive acknowledged events without a consumer receipt after a grace period.
        return db.query("""
            SELECT transaction_id FROM payment_outbox WHERE consumed_at IS NULL
              AND (published_at IS NULL OR published_at < now() - interval '2 minutes')
            ORDER BY created_at, transaction_id LIMIT 25
            """, (r,i) -> r.getObject(1,UUID.class));
    }

    public void published(UUID id) {
        db.update("UPDATE payment_outbox SET published_at=clock_timestamp() WHERE transaction_id=?",id);
    }

    @Transactional
    public void deliver(UUID id) {
        // Only committed postings determine recipients. Replays cannot reset read state.
        db.update("""
            INSERT INTO payment_notifications(owner_id,transaction_id)
            SELECT w.owner_id,j.id FROM journal j
            JOIN wallets w ON w.id IN (j.debit_wallet,j.credit_wallet)
            JOIN payment_outbox o ON o.transaction_id=j.id
            WHERE j.id=? ON CONFLICT DO NOTHING
            """,id);
        db.update("""
            UPDATE payment_outbox SET consumed_at=clock_timestamp()
            WHERE transaction_id=? AND consumed_at IS NULL
            """,id);
    }

    public List<Notice> recent(UUID owner) {
        return db.query("""
            SELECT p.id, p.reference_no, p.kind, w.id=p.debit_wallet AS outgoing,
                   CASE WHEN w.id=p.debit_wallet THEN p.credit_name ELSE p.debit_name END,
                   p.amount_paise, p.resolved_at, n.read_at IS NULL
            FROM payment_notifications n JOIN payment_attempts p ON p.id=n.transaction_id
            JOIN wallets w ON w.owner_id=n.owner_id
            WHERE n.owner_id=? ORDER BY p.resolved_at DESC,p.reference_no DESC LIMIT 30
            """,(r,i)-> new Notice(r.getObject(1,UUID.class),"LF-"+r.getLong(2),r.getString(3),
            r.getBoolean(4)?"DEBIT":"CREDIT",r.getString(5),r.getLong(6),
            r.getObject(7,OffsetDateTime.class),r.getBoolean(8)),owner);
    }

    public boolean markRead(UUID owner,UUID id) {
        return db.update("""
            UPDATE payment_notifications SET read_at=coalesce(read_at,now())
            WHERE owner_id=? AND transaction_id=?
            """,owner,id)==1;
    }
}
