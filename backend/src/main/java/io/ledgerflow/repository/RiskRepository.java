package io.ledgerflow.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RiskRepository {
    private final JdbcTemplate db;
    public RiskRepository(JdbcTemplate db) { this.db = db; }

    public record Usage(OffsetDateTime now, long sentPaise, long lastMinute) {}
    public record Check(UUID transactionId, OffsetDateTime checkedAt, int score,
                        boolean largeAmount, boolean rapid, boolean dailyLimit, boolean frequencyLimit) {}
    public record Event(String reference, long amountPaise, Check check) {}

    public Usage usage(UUID owner) {
        // Use the database clock after wallet locking. The 60-second window can cross midnight.
        return db.queryForObject("""
            WITH t AS (SELECT statement_timestamp() AS stamp),
            bounds AS (SELECT stamp, date_trunc('day',stamp,'Asia/Kolkata') AS midnight,
                              stamp - interval '60 seconds' AS cutoff FROM t)
            SELECT stamp, coalesce(sum(amount_paise) FILTER (WHERE resolved_at >= midnight),0),
                   count(p.id) FILTER (WHERE resolved_at > cutoff)
            FROM bounds LEFT JOIN payment_attempts p ON p.owner_id=? AND p.kind='TRANSFER'
              AND p.status='COMPLETED' AND p.resolved_at >= least(midnight,cutoff)
            GROUP BY stamp
            """, (r,i) -> new Usage(r.getObject(1,OffsetDateTime.class),r.getLong(2),r.getLong(3)),owner);
    }

    public void save(Check c) {
        db.update("""
            INSERT INTO transfer_risk(transaction_id,checked_at,score,large_amount,rapid,daily_limit,frequency_limit)
            VALUES (?,?,?,?,?,?,?)
            """,c.transactionId(),c.checkedAt(),c.score(),c.largeAmount(),c.rapid(),c.dailyLimit(),c.frequencyLimit());
    }

    public List<Event> recent(UUID owner) {
        return db.query("""
            SELECT p.reference_no,p.amount_paise,c.* FROM payment_attempts p
            JOIN transfer_risk c ON p.id=c.transaction_id
            WHERE p.owner_id=? AND c.score>0 ORDER BY c.checked_at DESC LIMIT 10
            """,(r,i)->new Event("LF-"+r.getLong(1),r.getLong(2),
                new Check(r.getObject(3,UUID.class),r.getObject(4,OffsetDateTime.class),r.getInt(5),
                          r.getBoolean(6),r.getBoolean(7),r.getBoolean(8),r.getBoolean(9))),owner);
    }
}
