package io.ledgerflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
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
class RefundTest {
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

    static final String CHECK="/wallets/me/reconciliation";

    ResultActions refund(User u,String original,UUID key) throws Exception {
        return api.perform(post(ROOT+TX+"/"+original+"/refund")
                .header("Authorization",u.token()).header("Idempotency-Key",key));
    }

    String send() throws Exception {
        postId(null,100000);
        return postId(b,50000);
    }

    @Test void preservesOriginalAndReversesExactlyOnce() throws Exception {
        String original=send();
        UUID key=UUID.randomUUID();
        var receipt=data(refund(b,original,key));
        assertThat(data(refund(b,original,key))).isEqualTo(receipt);
        String id=receipt.get("transactionId").asText();
        read(a,TX+"/"+original).andExpect(jsonPath("$.refundedBy").value(id))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        read(b,TX+"/"+id).andExpect(jsonPath("$.refundOf").value(original))
                .andExpect(jsonPath("$.direction").value("DEBIT"));
        read(a,TX+"?type=REFUND&direction=CREDIT").andExpect(jsonPath("$.totalElements").value(1));
        read(a,TX+"/"+id+"/entries").andExpect(jsonPath("$[0].accountRef").value(b.wallet().toString()))
                .andExpect(jsonPath("$[1].accountRef").value(a.wallet().toString()));
        read(c,TX+"/"+id).andExpect(status().isNotFound());
        read(a,CHECK).andExpect(jsonPath("$.matched").value(true)).andExpect(jsonPath("$.storedPaise").value(100000));
        read(b,CHECK).andExpect(jsonPath("$.matched").value(true)).andExpect(jsonPath("$.storedPaise").value(0));
        refund(a,id,UUID.randomUUID()).andExpect(status().isNotFound());
        refund(b,original,UUID.randomUUID()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ALREADY_REFUNDED"));
    }

    @Test void ownershipAndKeyScope() throws Exception {
        String deposit=postId(null,100000);
        refund(a,deposit,UUID.randomUUID()).andExpect(status().isNotFound());
        String first=postId(b,1000), second=postId(b,2000);
        refund(a,first,UUID.randomUUID()).andExpect(status().isNotFound());
        refund(c,first,UUID.randomUUID()).andExpect(status().isNotFound());
        api.perform(post(ROOT+TX+"/"+first+"/refund")).andExpect(status().isUnauthorized());
        api.perform(get(ROOT+CHECK)).andExpect(status().isUnauthorized());
        UUID key=UUID.randomUUID();
        refund(b,first,key).andExpect(status().isOk());
        refund(b,second,key).andExpect(status().isConflict());
    }

    @org.junit.jupiter.api.RepeatedTest(10) void concurrentRefundsWithDifferentKeys() throws Exception {
        String id=send();
        var gate=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)){
            Callable<Integer> run=()->{
                gate.await(5,TimeUnit.SECONDS);
                return refund(b,id,UUID.randomUUID()).andReturn().getResponse().getStatus();
            };
            var x=pool.submit(run);
            var y=pool.submit(run);
            assertThat(List.of(x.get(15,TimeUnit.SECONDS),y.get(15,TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200,422);
        }
        read(a,CHECK).andExpect(jsonPath("$.storedPaise").value(100000));
        read(b,CHECK).andExpect(jsonPath("$.storedPaise").value(0));
    }

    @Test void spentFundsBlockRefund() throws Exception {
        String id=send();
        api.perform(post(ROOT+"/transfers").header("Authorization",b.token())
                .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json")
                .content("{\"amountPaise\":1,\"recipientWalletId\":\""+c.wallet()+"\"}"))
                .andExpect(status().isOk());
        refund(b,id,UUID.randomUUID()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));
        read(a,CHECK).andExpect(jsonPath("$.storedPaise").value(50000));
        read(b,CHECK).andExpect(jsonPath("$.matched").value(true)).andExpect(jsonPath("$.storedPaise").value(49999));
    }

    @Test void discrepancyIsReportedWithoutChangingFunds() throws Exception {
        read(a,CHECK).andExpect(jsonPath("$.matched").value(true));
        send();
        sql.update("UPDATE wallets SET balance_paise=50300 WHERE id=?",a.wallet());
        read(a,CHECK).andExpect(jsonPath("$.matched").value(false))
                .andExpect(jsonPath("$.ledgerPaise").value(50000))
                .andExpect(jsonPath("$.differencePaise").value(300));
        read(a,"/wallets/me").andExpect(jsonPath("$.balancePaise").value(50300));
        read(b,CHECK).andExpect(jsonPath("$.matched").value(true));
    }

    @Test void outboxRollbackAllowsSafeResume() throws Exception {
        String id=send();
        UUID key=UUID.randomUUID();
        sql.execute("ALTER TABLE payment_outbox ADD CONSTRAINT fail_refund CHECK(false) NOT VALID");
        try {
            assertThatThrownBy(()->refund(b,id,key)).hasStackTraceContaining("fail_refund");
        } finally {
            sql.execute("ALTER TABLE payment_outbox DROP CONSTRAINT fail_refund");
        }
        read(b,TX+"/by-request/"+key).andExpect(jsonPath("$.status").value("PENDING"));
        read(a,CHECK).andExpect(jsonPath("$.storedPaise").value(50000));
        refund(b,id,key).andExpect(status().isOk());
        read(a,CHECK).andExpect(jsonPath("$.storedPaise").value(100000));
    }

    @AfterAll static void close() throws IOException { db.close(); }
}
