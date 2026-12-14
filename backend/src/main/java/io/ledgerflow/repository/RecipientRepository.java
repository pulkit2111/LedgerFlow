package io.ledgerflow.repository;

import io.ledgerflow.dto.History.Profile;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class RecipientRepository {
    private final JdbcTemplate db;
    private static final String PROFILE = """
            SELECT w.id, a.display_name, a.payment_handle
            FROM wallets w JOIN accounts a ON a.id=w.owner_id
            """;
    private static final RowMapper<Profile> ROW = (r,i) ->
            new Profile(r.getObject(1,UUID.class), r.getString(2), r.getString(3));

    public RecipientRepository(JdbcTemplate db) {
        this.db = db;
    }

    public Optional<Profile> mine(UUID owner) {
        return db.query(PROFILE + " WHERE a.id=?", ROW, owner).stream().findFirst();
    }

    public Optional<Profile> resolve(UUID owner, String handle) {
        return db.query(PROFILE + " WHERE a.payment_handle=? AND a.id<>?", ROW, handle, owner)
                .stream().findFirst();
    }

    public boolean set(UUID owner, String name, String handle) {
        return db.update("""
                UPDATE accounts SET display_name=?, payment_handle=?
                WHERE id=? AND (payment_handle IS NULL OR payment_handle=?)
                """,name,handle,owner,handle)==1;
    }
}
