package io.ledgerflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentTest {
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
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate sql;

    @Autowired JwtEncoder encoder;
    UUID owner, sender, recipient;
    String token;
    static final String DEPOSIT = "/api/v1/wallets/me/deposits";
    static final String TRANSFER = "/api/v1/transfers";

    @BeforeEach void setup() {
        owner = UUID.randomUUID();
        sender = create(owner);
        recipient = create(UUID.randomUUID());
        UUID sid=UUID.randomUUID();
        sql.update("insert into auth_sessions values (?,?,now()+interval '1 hour',null)",sid,owner);
        var claims = JwtClaimsSet.builder().claim("sid",sid.toString()).issuer("ledgerflow").subject(owner.toString())
                .expiresAt(java.time.Instant.now().plusSeconds(120)).build();
        token = "Bearer " + encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    UUID create(UUID user) {
        UUID id = UUID.randomUUID();
        sql.update("insert into accounts(id,email,password_hash) values(?,?,'unused')",
                user, user + "@example.org");
        sql.update("insert into wallets(id,owner_id) values(?,?)", id, user);
        return id;
    }

    long balance(UUID wallet) {
        return sql.queryForObject("select balance_paise from wallets where id=?", Long.class, wallet);
    }

    ResultActions request(String url, UUID key, String body) throws Exception {
        return api.perform(post(url).header("Authorization", token).header("Idempotency-Key",key)
                .contentType("application/json").content(body));
    }

    String transfer(UUID to, int amount) {
        return "{\"recipientWalletId\":\"" + to + "\",\"amountPaise\":" + amount + "}";
    }

    void fund() throws Exception {
        request(DEPOSIT,UUID.randomUUID(),"{\"amountPaise\":100000}").andExpect(status().isOk());
    }

    @Autowired io.micrometer.core.instrument.MeterRegistry meters;

    double transfers(String outcome) {
        return meters.get("ledgerflow.payments").tags("kind","TRANSFER","outcome",outcome).counter().count();
    }

    @Test void countsEachSettlementOnce() throws Exception {
        double success=transfers("completed"), declines=transfers("declined");
        UUID rejected=UUID.randomUUID(), paid=UUID.randomUUID();
        for (int i=0; i<2; i++) request(TRANSFER,rejected,transfer(recipient,1))
                .andExpect(status().isUnprocessableEntity());
        fund();
        for (int i=0; i<2; i++) request(TRANSFER,paid,transfer(recipient,1))
                .andExpect(status().isOk());
        assertThat(transfers("completed")).isEqualTo(success+1);
        assertThat(transfers("declined")).isEqualTo(declines+1);
        api.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
    }

    @Test void retryTransferAndCheckBooks() throws Exception {
        fund();
        UUID key = UUID.randomUUID();
        String body = transfer(recipient,50000);
        String receipt = request(TRANSFER,key,body).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        request(TRANSFER,key,body).andExpect(content().string(receipt));
        request(TRANSFER,key,transfer(recipient,1)).andExpect(status().isConflict());
        assertThat(balance(sender)).isEqualTo(50000);
        assertThat(balance(recipient)).isEqualTo(50000);
        var id = UUID.fromString(mapper.readTree(receipt).get("transactionId").asText());
        assertThat(sql.queryForObject("""
            select count(*) from ledger_entries where transaction_id=? and amount_paise=50000
            and ((side='DEBIT' and account_ref=?) or (side='CREDIT' and account_ref=?))
            """,Integer.class,id,sender.toString(),recipient.toString())).isEqualTo(2);
        assertThat(sql.queryForObject("select count(*) from payment_outbox where transaction_id=?",
                Integer.class,id)).isOne();
    }

    List<Integer> race(int n, Callable<Integer> call) throws Exception {
        try (var pool = Executors.newFixedThreadPool(n)) {
            var gate = new CyclicBarrier(n);
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i=0; i<n; i++) futures.add(pool.submit(() -> {
                gate.await(10, TimeUnit.SECONDS);
                return call.call();
            }));
            List<Integer> results = new ArrayList<>();
            for (var f : futures) results.add(f.get(20, TimeUnit.SECONDS));
            return results;
        }
    }

    @Test void simultaneousRetries() throws Exception {
        UUID key = UUID.randomUUID();
        assertThat(race(5, () -> request(DEPOSIT,key,"{\"amountPaise\":100000}")
                .andReturn().getResponse().getStatus())).containsOnly(200);
        assertThat(balance(sender)).isEqualTo(100000);
    }

    @Test void simultaneousSpending() throws Exception {
        fund();
        assertThat(race(2, () -> request(TRANSFER,UUID.randomUUID(),transfer(recipient,80000))
                .andReturn().getResponse().getStatus())).containsExactlyInAnyOrder(200,422);
        assertThat(balance(sender)).isEqualTo(20000);
        assertThat(balance(recipient)).isEqualTo(80000);
    }

    @Test void failedOutboxRollsBackTransfer() throws Exception {
        fund();
        UUID key = UUID.randomUUID();
        double before=transfers("completed");
        sql.execute("alter table payment_outbox add constraint fail_event check(false) not valid");
        try {
            assertThatThrownBy(() -> request(TRANSFER,key,transfer(recipient,50000)))
                    .hasStackTraceContaining("fail_event");
            assertThat(transfers("completed")).isEqualTo(before);
            assertThat(balance(sender)).isEqualTo(100000);
            assertThat(balance(recipient)).isZero();
            assertThat(sql.queryForObject("select count(*) from journal where request_key=?",
                    Integer.class,key)).isZero();
        } finally {
            sql.execute("alter table payment_outbox drop constraint fail_event");
        }
    }

    @Test void insufficientFundsHasSpecificCode() throws Exception {
        request(TRANSFER, UUID.randomUUID(), transfer(recipient, 1))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"))
                .andExpect(jsonPath("$.message").value("Insufficient funds"));
        assertThat(balance(sender)).isZero();
        assertThat(balance(recipient)).isZero();
    }

    @Test void balanceLimitHasDifferentCode() throws Exception {
        sql.update("update wallets set balance_paise=? where id=?", Long.MAX_VALUE, sender);
        request(DEPOSIT, UUID.randomUUID(), "{\"amountPaise\":1}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BALANCE_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.message").value("Balance limit exceeded"));
        assertThat(balance(sender)).isEqualTo(Long.MAX_VALUE);
    }

    @Test void invalidPayments() throws Exception {
        api.perform(post(DEPOSIT)).andExpect(status().isUnauthorized());
        for (String value : List.of("0","-1","1.5","null")) {
            request(DEPOSIT,UUID.randomUUID(),"{\"amountPaise\":"+value+"}").andExpect(status().isBadRequest());
        }
        request(TRANSFER,UUID.randomUUID(),transfer(sender,1)).andExpect(status().isBadRequest());
        request(TRANSFER,UUID.randomUUID(),transfer(UUID.randomUUID(),1)).andExpect(status().isNotFound());
        assertThat(balance(sender)).isZero();
    }

    @Test void dailyBoundaryAndReplay() throws Exception {
        request(DEPOSIT,UUID.randomUUID(),"{\"amountPaise\":11000000}").andExpect(status().isOk());
        request(TRANSFER,UUID.randomUUID(),transfer(recipient,10000000)).andExpect(status().isOk());
        UUID key=UUID.randomUUID();
        for(int i=0;i<2;i++) request(TRANSFER,key,transfer(recipient,1))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("DAILY_TRANSFER_LIMIT"));
        assertThat(balance(recipient)).isEqualTo(10000000);
        api.perform(get("/api/v1/risk/me").header("Authorization",token))
                .andExpect(jsonPath("$.usage.sentPaise").value(10000000))
                .andExpect(jsonPath("$.flags.length()").value(2))
                .andExpect(jsonPath("$.flags[0].check.score").value(100))
                .andExpect(jsonPath("$.flags[1].check.score").value(40));
        api.perform(get("/api/v1/risk/me")).andExpect(status().isUnauthorized());
        setup();
        api.perform(get("/api/v1/risk/me").header("Authorization",token))
                .andExpect(jsonPath("$.flags.length()").value(0));
    }

    @Test void rollingMinuteAndRecovery() throws Exception {
        fund();
        for(int i=0;i<5;i++) request(TRANSFER,UUID.randomUUID(),transfer(recipient,10)).andExpect(status().isOk());
        request(TRANSFER,UUID.randomUUID(),transfer(recipient,10))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("TRANSFER_FREQUENCY_LIMIT"));
        assertThat(balance(recipient)).isEqualTo(50);
        sql.update("UPDATE payment_attempts SET resolved_at=now()-interval '65 seconds' WHERE owner_id=?",owner);
        request(TRANSFER,UUID.randomUUID(),transfer(recipient,10)).andExpect(status().isOk());
    }

    @Test void concurrentTransfersShareDailyAllowance() throws Exception {
        request(DEPOSIT,UUID.randomUUID(),"{\"amountPaise\":15000000}").andExpect(status().isOk());
        assertThat(race(2, () -> request(TRANSFER,UUID.randomUUID(),transfer(recipient,6000000))
                .andReturn().getResponse().getStatus())).containsExactlyInAnyOrder(200,422);
        assertThat(balance(recipient)).isEqualTo(6000000);
    }
}
