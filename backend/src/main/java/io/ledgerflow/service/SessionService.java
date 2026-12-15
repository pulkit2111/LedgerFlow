package io.ledgerflow.service;

import io.ledgerflow.repository.SessionRepository;
import io.ledgerflow.exception.ApiProblem;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SessionService {
    private final SessionRepository sessions;
    private final JwtEncoder encoder;
    private final SecretKey key;
    private final SecureRandom random=new SecureRandom();
    private final int lifetime;

    public SessionService(SessionRepository sessions,JwtEncoder encoder,SecretKey key,
                          @Value("${ledgerflow.access-seconds:900}") int lifetime) {
        this.sessions=sessions;
        this.encoder=encoder;
        this.key=key;
        if (lifetime<1 || lifetime>900) throw new IllegalArgumentException("Invalid access lifetime");
        this.lifetime=lifetime;
    }

    public record Tokens(String accessToken,String tokenType,int expiresIn,String refreshToken) {
        @Override public String toString() { return "Tokens[redacted]"; }
    }

    private byte[] digest(String value) {
        try {
            Mac mac=Mac.getInstance("HmacSHA256");
            mac.init(key);
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }

    // Each increment commits independently, even when authentication subsequently fails.
    public void limit(String operation,String email) {
        int total=sessions.count(digest("global:"+operation));
        if (total==1) sessions.clean();
        if (total>120 || sessions.count(digest(operation+":"+email.toLowerCase(Locale.ROOT)))>5) {
            if (total<=121) sessions.event(null,"AUTH_LIMITED");
            throw new ApiProblem(HttpStatus.TOO_MANY_REQUESTS,"AUTH_LIMITED","Too many attempts. Wait one minute.");
        }
    }

    private Tokens issue(UUID owner,UUID sid) {
        byte[] bytes=new byte[32];
        random.nextBytes(bytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.store(sid,digest("refresh:"+token));
        Instant now=Instant.now();
        var claims=JwtClaimsSet.builder().issuer("ledgerflow").subject(owner.toString())
                .id(UUID.randomUUID().toString()).claim("sid",sid.toString())
                .issuedAt(now).expiresAt(now.plusSeconds(lifetime)).build();
        var header=JwsHeader.with(MacAlgorithm.HS256).build();
        return new Tokens(encoder.encode(JwtEncoderParameters.from(header,claims)).getTokenValue(),
                "Bearer",lifetime,token);
    }

    @Transactional
    public Tokens start(UUID owner) {
        UUID sid=UUID.randomUUID();
        sessions.create(sid,owner);
        sessions.event(owner,"LOGIN");
        return issue(owner,sid);
    }

    @Transactional
    public Optional<Tokens> rotate(String raw) {
        byte[] hash=digest("refresh:"+raw);
        var grant=sessions.lock(hash).orElse(null);
        if (grant==null || !grant.active()) return Optional.empty();
        if (grant.used()) {
            sessions.revoke(grant.session(),grant.owner());
            sessions.event(grant.owner(),"REFRESH_REUSE");
            return Optional.empty(); // Commit revocation before returning 401.
        }
        sessions.consume(hash);
        sessions.event(grant.owner(),"REFRESH");
        return Optional.of(issue(grant.owner(),grant.session()));
    }

    @Transactional
    public void logout(Jwt jwt) {
        UUID owner=UUID.fromString(jwt.getSubject());
        sessions.revoke(UUID.fromString(jwt.getClaimAsString("sid")),owner);
        sessions.event(owner,"LOGOUT");
    }

    public void audit(UUID owner,String event) { sessions.event(owner,event); }
}
