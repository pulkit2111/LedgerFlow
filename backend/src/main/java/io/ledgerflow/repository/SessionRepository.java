package io.ledgerflow.repository;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SessionRepository {
    private final JdbcTemplate db;
    public SessionRepository(JdbcTemplate db) { this.db=db; }

    public record Grant(UUID session, UUID owner, boolean used, boolean active) {}

    public void create(UUID sid, UUID owner) {
        db.update("INSERT INTO auth_sessions VALUES (?,?,clock_timestamp()+interval '8 hours',NULL)",sid,owner);
    }

    public boolean active(UUID sid, UUID owner) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM auth_sessions WHERE id=? AND owner_id=?
                AND revoked_at IS NULL AND expires_at>clock_timestamp())
            """,Boolean.class,sid,owner));
    }

    public void store(UUID sid,byte[] digest) {
        db.update("INSERT INTO refresh_tokens(session_id,digest) VALUES (?,?)",sid,digest);
    }

    public Optional<Grant> lock(byte[] digest) {
        return db.query("""
            SELECT s.id,s.owner_id,t.used_at IS NOT NULL,
                s.revoked_at IS NULL AND s.expires_at>clock_timestamp()
            FROM auth_sessions s JOIN refresh_tokens t ON t.session_id=s.id
            WHERE t.digest=? FOR UPDATE OF s,t
            """,(r,i)->new Grant(r.getObject(1,UUID.class),r.getObject(2,UUID.class),
                    r.getBoolean(3),r.getBoolean(4)),digest).stream().findFirst();
    }

    public void consume(byte[] digest) {
        db.update("UPDATE refresh_tokens SET used_at=clock_timestamp() WHERE digest=?",digest);
    }

    public void revoke(UUID sid,UUID owner) {
        db.update("UPDATE auth_sessions SET revoked_at=clock_timestamp() WHERE id=? AND owner_id=? AND revoked_at IS NULL",sid,owner);
    }

    public void event(UUID owner,String event) {
        db.update("INSERT INTO auth_events(owner_id,event) VALUES (?,?)",owner,event);
    }

    public int count(byte[] bucket) {
        return db.queryForObject("""
            INSERT INTO auth_windows AS w VALUES (?,statement_timestamp()+interval '1 minute',1)
            ON CONFLICT (bucket) DO UPDATE SET
              attempts=CASE WHEN w.expires_at<=statement_timestamp() THEN 1 ELSE w.attempts+1 END,
              expires_at=CASE WHEN w.expires_at<=statement_timestamp() THEN excluded.expires_at ELSE w.expires_at END
            RETURNING attempts
            """,Integer.class,bucket);
    }

    public void clean() {
        db.update("DELETE FROM auth_windows WHERE expires_at < now()");
        db.update("DELETE FROM auth_sessions WHERE expires_at < now()");
        db.update("DELETE FROM auth_events WHERE occurred_at < now()-interval '30 days'");
    }
}
