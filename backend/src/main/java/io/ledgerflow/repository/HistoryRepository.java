package io.ledgerflow.repository;

import io.ledgerflow.dto.History.*;
import io.ledgerflow.exception.ApiProblem;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class HistoryRepository {
    private final NamedParameterJdbcTemplate db;
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    // Every read has a viewer. A declined transfer must never appear as incoming money.
    private static final String SCOPE = """
             FROM payment_attempts p
             WHERE (p.owner_id=:viewer OR
                   (p.status='COMPLETED' AND p.kind IN ('TRANSFER','REFUND')
                    AND p.credit_wallet=(SELECT id FROM wallets WHERE owner_id=:viewer)))
            """;

    private static final String COLUMNS = """
            SELECT p.id, p.reference_no, p.kind,
                   CASE WHEN p.owner_id=:viewer AND p.kind IN ('TRANSFER','REFUND') THEN 'DEBIT' ELSE 'CREDIT' END AS direction,
                   p.debit_name, p.credit_name, p.amount_paise, p.status, p.failure_code, p.created_at, p.resolved_at,
                   p.refund_of, (SELECT j.id FROM journal j WHERE j.refund_of=p.id) AS refunded_by
            """;

    public HistoryRepository(NamedParameterJdbcTemplate db) {
        this.db = db;
    }

    private Item read(ResultSet r, int row) throws SQLException {
        String direction = r.getString("direction");
        String sender = r.getString("debit_name");
        String recipient = r.getString("credit_name");
        return new Item(r.getObject("id", UUID.class), "LF-" + r.getLong("reference_no"),
                r.getString("kind"), direction, sender, recipient,
                "DEBIT".equals(direction) ? recipient : sender,
                r.getLong("amount_paise"), "INR", r.getString("status"), r.getString("failure_code"),
                india(r.getObject("created_at", OffsetDateTime.class)),
                india(r.getObject("resolved_at", OffsetDateTime.class)),
                r.getObject("refund_of", UUID.class), r.getObject("refunded_by", UUID.class));
    }

    private OffsetDateTime india(OffsetDateTime timestamp) {
        return timestamp == null ? null : timestamp.atZoneSameInstant(INDIA).toOffsetDateTime();
    }

    public Page page(UUID viewer, Query query) {
        var params = new MapSqlParameterSource("viewer",viewer);
        StringBuilder where = new StringBuilder(SCOPE);
        if (query.from() != null) {
            where.append(" AND p.created_at >= :start");
            params.addValue("start", query.from().atStartOfDay(INDIA).toOffsetDateTime());
        }
        if (query.to() != null) {
            where.append(" AND p.created_at < :end");
            params.addValue("end", query.to().plusDays(1).atStartOfDay(INDIA).toOffsetDateTime());
        }
        if (query.minAmountPaise() != null) {
            where.append(" AND p.amount_paise >= :minAmount");
            params.addValue("minAmount",query.minAmountPaise());
        }
        if (query.maxAmountPaise() != null) {
            where.append(" AND p.amount_paise <= :maxAmount");
            params.addValue("maxAmount",query.maxAmountPaise());
        }
        if (query.type() != null) {
            where.append(" AND p.kind=:type");
            params.addValue("type",query.type().name());
        }
        if (query.status() != null) {
            where.append(" AND p.status=:status");
            params.addValue("status",query.status().name());
        }
        if (query.direction() != null) {
            where.append(query.direction() == Direction.DEBIT
                    ? " AND p.owner_id=:viewer AND p.kind IN ('TRANSFER','REFUND')"
                    : " AND (p.owner_id<>:viewer OR p.kind='DEPOSIT')");
        }
        if (query.reference() != null) {
            where.append(" AND p.reference_no=:number");
            params.addValue("number",Long.parseLong(query.reference().substring(3)));
        }
        long total = db.queryForObject("SELECT count(*)" + where, params, Long.class);
        params.addValue("limit",query.size()).addValue("offset",(long)query.page()*query.size());
        var items = db.query(COLUMNS + where +
                " ORDER BY p.created_at DESC, p.reference_no DESC LIMIT :limit OFFSET :offset",
                params, this::read);
        return new Page(items,query.page(),query.size(),total,(total+query.size()-1)/query.size());
    }

    public Item detail(UUID viewer, UUID transactionId) {
        return db.query(COLUMNS + SCOPE + " AND p.id=:id",
                new MapSqlParameterSource("viewer",viewer).addValue("id", transactionId), this::read)
                .stream().findFirst().orElseThrow(ApiProblem::missing);
    }

    public Item byKey(UUID owner, UUID key) {
        return db.query(COLUMNS + " FROM payment_attempts p WHERE p.owner_id=:viewer AND p.request_key=:key",
                new MapSqlParameterSource("viewer",owner).addValue("key", key), this::read)
                .stream().findFirst().orElseThrow(ApiProblem::missing);
    }

    public List<Entry> entries(UUID viewer, UUID transactionId) {
        var params = new MapSqlParameterSource("viewer",viewer).addValue("id",transactionId);
        return db.query("""
                SELECT side,account_ref,amount_paise FROM ledger_entries
                WHERE transaction_id IN (SELECT p.journal_id
                """ + SCOPE + " AND p.id=:id) ORDER BY side DESC", params,
                (r,i) -> new Entry(r.getString(1),r.getString(2),r.getLong(3),"INR"));
    }
}
