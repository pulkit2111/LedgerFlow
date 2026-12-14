package io.ledgerflow.repository;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ReconciliationRepository {
    private final JdbcTemplate db;

    public ReconciliationRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Report(UUID walletId, long storedPaise, BigDecimal ledgerPaise,
                         BigDecimal differencePaise, boolean matched) {}

    public Optional<Report> check(UUID owner) {
        return db.query("""
                SELECT wallet_id, stored_paise, ledger_paise, difference_paise
                FROM wallet_reconciliation WHERE owner_id=?
                """, (r,i) -> new Report(r.getObject(1, UUID.class),r.getLong(2),
                r.getBigDecimal(3),r.getBigDecimal(4),r.getBigDecimal(4).signum()==0),
                owner).stream().findFirst();
    }
}
