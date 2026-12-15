package io.ledgerflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class HistoryTest {
    static final EmbeddedPostgres db;
    static {
        try {
            db = EmbeddedPostgres.builder().setServerConfig("unix_socket_directories", "").start();
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> db.getJdbcUrl("postgres", "postgres"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "");
        r.add("ledgerflow.jwt-secret", () -> "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
    }

    @Autowired MockMvc api;
    @Autowired ObjectMapper json;
    @Autowired JwtEncoder encoder;
    @Autowired JdbcTemplate sql;

    static final String ROOT="/api/v1";
    static final String TX="/transactions";
    static final String ME="/accounts/me/profile";
    static final String RESOLVE="/recipients/resolve?handle=";
    record User(UUID id, UUID wallet, String token) {}
    User a,b,c;

    User user() {
        UUID id=UUID.randomUUID(), wallet=UUID.randomUUID();
        sql.update("INSERT INTO accounts(id,email,password_hash) VALUES(?,?,'unused')",id,id+"@example.org");
        sql.update("INSERT INTO wallets(id,owner_id) VALUES(?,?)",wallet,id);
        UUID sid=UUID.randomUUID();
        sql.update("insert into auth_sessions values (?,?,now()+interval '1 hour',null)",sid,id);
        var claims=JwtClaimsSet.builder().claim("sid",sid.toString()).issuer("ledgerflow").subject(id.toString())
                .expiresAt(Instant.now().plusSeconds(300)).build();
        var header=JwsHeader.with(MacAlgorithm.HS256).build();
        return new User(id,wallet,"Bearer "+encoder.encode(JwtEncoderParameters.from(header,claims)).getTokenValue());
    }

    @BeforeEach void init() {
        a=user();
        b=user();
        c=user();
    }

    ResultActions read(User u,String path) throws Exception {
        return api.perform(get(ROOT+path).header("Authorization",u.token()));
    }

    JsonNode data(ResultActions result) throws Exception {
        return json.readTree(result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    ResultActions set(User u,String name,String handle) throws Exception {
        return api.perform(put(ROOT+ME).header("Authorization",u.token()).contentType("application/json")
                .content(json.writeValueAsString(java.util.Map.of("displayName",name,"handle",handle))));
    }

    ResultActions pay(UUID key,User target,long amount) throws Exception {
        String path=target==null?"/wallets/me/deposits":"/transfers";
        String recipient=target==null?"":",\"recipientWalletId\":\""+target.wallet()+"\"";
        return api.perform(post(ROOT+path).header("Authorization",a.token())
                .header("Idempotency-Key",key).contentType("application/json")
                .content("{\"amountPaise\":"+amount+recipient+"}"));
    }

    String postId(User target,long amount) throws Exception {
        return data(pay(UUID.randomUUID(),target,amount)).get("transactionId").asText();
    }

    @Test void exactHandleAndProfilePrivacy() throws Exception {
        set(b,"Rahul Kumar","Rahul_12").andExpect(status().isOk());
        read(b,ME).andExpect(jsonPath("$.handle").value("rahul_12"));
        read(a,RESOLVE+"RAHUL_12").andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Rahul Kumar"))
                .andExpect(jsonPath("$.walletId").value(b.wallet().toString()))
                .andExpect(jsonPath("$.email").doesNotExist()).andExpect(jsonPath("$.balancePaise").doesNotExist());
        read(a,RESOLVE+"rah").andExpect(status().isNotFound());
        read(b,RESOLVE+"rahul_12").andExpect(status().isNotFound());
        set(a,"Pulkit","RAHUL_12").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HANDLE_TAKEN"));
        set(b,"Another","other").andExpect(status().isConflict());
        set(a,"  ","test").andExpect(status().isBadRequest());
        set(a,"Pulkit","%").andExpect(status().isBadRequest());
    }

    @Test void participantViewsAndHistoricNames() throws Exception {
        set(a,"Pulkit","pulkit").andExpect(status().isOk());
        set(b,"Priya","priya").andExpect(status().isOk());
        String dep=postId(null,100000);
        String transfer=postId(b,50000);
        set(b,"Changed Name","priya").andExpect(status().isOk());
        var sent=data(read(a,TX+"/"+transfer));
        assertThat(sent.get("direction").asText()).isEqualTo("DEBIT");
        assertThat(sent.get("counterpartyName").asText()).isEqualTo("Priya");
        String ref=sent.get("reference").asText();
        assertThat(ref).matches("LF-[0-9]+");
        read(a,TX+"?reference="+ref).andExpect(jsonPath("$.totalElements").value(1));
        read(b,TX+"?direction=CREDIT").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].counterpartyName").value("Pulkit"))
                .andExpect(jsonPath("$.content[0].reference").value(ref));
        read(b,TX+"/"+transfer+"/entries").andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].side").value("DEBIT")).andExpect(jsonPath("$[1].side").value("CREDIT"));
        read(a,TX+"/"+dep+"/entries").andExpect(jsonPath("$[0].accountRef").value("SIMULATED_CASH"));
        read(b,TX+"/"+dep).andExpect(status().isNotFound());
        read(c,TX+"/"+transfer).andExpect(status().isNotFound());
        read(c,TX+"/"+transfer+"/entries").andExpect(status().isNotFound());
        read(c,TX+"?reference="+ref).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test void failureDoesNotMoveMoneyAndRemainsFinal() throws Exception {
        UUID key=UUID.randomUUID();
        pay(key,b,50).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));
        var fail=data(read(a,TX+"/by-request/"+key));
        assertThat(fail.get("status").asText()).isEqualTo("FAILED");
        String id=fail.get("transactionId").asText();
        read(a,TX+"/"+id+"/entries").andExpect(content().json("[]"));
        read(b,TX+"/"+id).andExpect(status().isNotFound());
        read(b,TX).andExpect(jsonPath("$.totalElements").value(0));
        read(c,TX+"/by-request/"+key).andExpect(status().isNotFound());
        postId(null,100);
        pay(key,b,50).andExpect(status().isUnprocessableEntity());
        pay(key,b,70).andExpect(status().isConflict());
        pay(key,null,50).andExpect(status().isConflict());
        read(a,TX+"?status=FAILED").andExpect(jsonPath("$.totalElements").value(1));
        postId(b,50);
        assertThat(sql.queryForObject("SELECT count(*) FROM journal WHERE owner_id=?",Long.class,a.id())).isEqualTo(2);
    }

    @Test void interruptedPostingResumesOnlyOnce() throws Exception {
        postId(null,100);
        UUID key=UUID.randomUUID();
        sql.execute("ALTER TABLE payment_outbox ADD CONSTRAINT reject_event CHECK(false) NOT VALID");
        try {
            assertThatThrownBy(()->pay(key,b,30)).hasStackTraceContaining("reject_event");
        } finally {
            sql.execute("ALTER TABLE payment_outbox DROP CONSTRAINT reject_event");
        }
        var pending=data(read(a,TX+"/by-request/"+key));
        assertThat(pending.get("status").asText()).isEqualTo("PENDING");
        String id=pending.get("transactionId").asText();
        read(a,TX+"/"+id+"/entries").andExpect(content().json("[]"));
        read(b,TX+"/"+id).andExpect(status().isNotFound());
        read(b,TX).andExpect(jsonPath("$.totalElements").value(0));
        pay(key,c,30).andExpect(status().isConflict());
        for(int i=0;i<2;i++) pay(key,b,30).andExpect(status().isOk()).andExpect(jsonPath("$.transactionId").value(id));
        read(a,TX+"/"+id).andExpect(jsonPath("$.status").value("COMPLETED"));
        assertThat(sql.queryForObject("SELECT balance_paise FROM wallets WHERE id=?",Long.class,b.wallet())).isEqualTo(30);
    }

    @Test void dateBoundariesAreIndianMidnightAndPaginationIsDeterministic() throws Exception {
        String first=postId(null,100);
        String second=postId(null,150);
        String third=postId(b,100);
        sql.update("UPDATE payment_attempts SET created_at='2026-12-12 18:29:59+00' WHERE id=?",UUID.fromString(first));
        sql.update("UPDATE payment_attempts SET created_at='2026-12-12 18:30:00+00' WHERE id IN (?,?)",
                UUID.fromString(second),UUID.fromString(third));
        String page=TX+"?from=2026-12-13&to=2026-12-13&size=1";
        read(a,page).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].transactionId").value(third));
        read(a,page+"&page=1").andExpect(jsonPath("$.content[0].transactionId").value(second));
        read(a,page+"&page=2").andExpect(jsonPath("$.content").isEmpty()).andExpect(jsonPath("$.totalElements").value(2));
        read(a,TX+"?to=2026-12-12").andExpect(jsonPath("$.totalElements").value(1));
        read(a,TX+"?minAmountPaise=100&maxAmountPaise=100&type=TRANSFER&status=COMPLETED&direction=DEBIT")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].transactionId").value(third));
        read(a,TX+"?direction=CREDIT&type=DEPOSIT").andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test void protectedAndValidated() throws Exception {
        for(String path : List.of(TX,ME,RESOLVE+"rahul",TX+"/"+UUID.randomUUID()+"/entries"))
            api.perform(get(ROOT+path)).andExpect(status().isUnauthorized());
        for(String query : List.of("size=0","size=101","page=-1","type=FAKE","status=OK","direction=DOWN",
                "minAmountPaise=-1","minAmountPaise=2&maxAmountPaise=1","reference=LF-xyz",
                "from=2026-02-29","from=2026-02-02&to=2026-01-02"))
            read(a,TX+"?"+query).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        read(a,TX+"/invalid").andExpect(status().isBadRequest());
        read(a,TX+"/"+UUID.randomUUID()).andExpect(status().isNotFound());
    }

    @AfterAll static void close() throws IOException {
        db.close();
    }
}
