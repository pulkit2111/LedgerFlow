package io.ledgerflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.time.Instant;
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
@org.springframework.test.annotation.DirtiesContext
@ActiveProfiles({"demo","kafka"})
@org.springframework.kafka.test.context.EmbeddedKafka(kraft=true,partitions=1,topics="ledgerflow.payments.v1",bootstrapServersProperty="spring.kafka.bootstrap-servers")
class NotificationTest {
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

    @Autowired io.ledgerflow.repository.NotificationRepository notifications;

    @Test void kafkaDeliveryAndReplay() throws Exception {
        postId(null,100000);
        String id=postId(b,50000);
        String path="/notifications";
        org.awaitility.Awaitility.await().atMost(35,java.util.concurrent.TimeUnit.SECONDS).untilAsserted(()->{
            assertThat(data(read(a,path)).path("items").size()).isEqualTo(2);
            var inbox=data(read(b,path));
            assertThat(inbox.path("enabled").asBoolean()).isTrue();
            assertThat(inbox.path("delivery").asText()).isEqualTo("kafka");
            assertThat(inbox.path("items").size()).isEqualTo(1);
            assertThat(inbox.at("/items/0/transactionId").asText()).isEqualTo(id);
            assertThat(inbox.at("/items/0/direction").asText()).isEqualTo("CREDIT");
            assertThat(inbox.at("/items/0/unread").asBoolean()).isTrue();
        });
        assertThat(data(read(c,path)).path("items").size()).isZero();
        String mark=ROOT+path+"/"+id+"/read";
        api.perform(get(ROOT+path)).andExpect(status().isUnauthorized());
        api.perform(patch(mark).header("Authorization",c.token())).andExpect(status().isNotFound());
        api.perform(patch(mark).header("Authorization",b.token())).andExpect(status().isNoContent());
        notifications.deliver(UUID.fromString(id));
        var inbox=data(read(b,path));
        assertThat(inbox.path("items").size()).isEqualTo(1);
        assertThat(inbox.at("/items/0/unread").asBoolean()).isFalse();
        assertThat(data(read(a,path)).at("/items/0/unread").asBoolean()).isTrue();
    }
    @AfterAll static void close() throws IOException {db.close();}
}
