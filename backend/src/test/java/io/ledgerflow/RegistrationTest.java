package io.ledgerflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.util.Objects;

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
class RegistrationTest {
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

private ResultActions submit(String action, String name, String password)
        throws Exception {

    String requestBody = """
            {
                "email": "%s@example.org",
                "password": "%s"
            }
            """.formatted(name, password);

    return api.perform(
            post("/api/v1/auth/" + action)
                    .contentType("application/json")
                    .content(Objects.requireNonNull(requestBody))
    );
}
    private String registerAndLogin(String name) throws Exception {
        submit("register", name, "example-password").andExpect(status().isCreated())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        var response = submit("login", name, "example-password").andExpect(status().isOk())
                .andReturn().getResponse();
        return "Bearer " + mapper.readTree(response.getContentAsString()).get("accessToken").asText();
    }

    private String wallet(String token) throws Exception {
        var response = api.perform(get("/api/v1/wallets/me").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.balancePaise").value(0)).andReturn().getResponse();
        return mapper.readTree(response.getContentAsString()).get("id").asText();
    }

    @Test void separateWallets() throws Exception {
        String pulkit = registerAndLogin("Pulkit");
        String rahul = registerAndLogin("Rahul");
        api.perform(get("/api/v1/accounts/me").header("Authorization", pulkit))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("pulkit@example.org"));
        String first = wallet(pulkit);
        assertThat(wallet(rahul)).isNotEqualTo(first);
        assertThat(wallet(pulkit)).isEqualTo(first);
    }

    @Test void rejectDuplicatesAndWrongPassword() throws Exception {
        registerAndLogin("Alice");
        submit("register", "alice", "another-password").andExpect(status().isConflict());
        submit("login", "alice", "another-password").andExpect(status().isUnauthorized());
        assertThat(sql.queryForObject("select count(*) from wallets w join accounts a on a.id=w.owner_id where a.email='alice@example.org'", Integer.class)).isOne();
    }

    @Test void rejectInvalidRequests() throws Exception {
        submit("register", "bob", "short").andExpect(status().isBadRequest());
        api.perform(get("/api/v1/wallets/me")).andExpect(status().isUnauthorized());
        api.perform(get("/api/v1/accounts/me").header("Authorization", "Bearer bad.token.here"))
                .andExpect(status().isUnauthorized());
    }

    @Test void failedWalletInsertRollsBackAccount() {
        sql.execute("alter table wallets add constraint simulate_failure check(false) not valid");
        try {
            assertThatThrownBy(() -> submit("register","rollback","example-password"))
                    .hasStackTraceContaining("simulate_failure");
            assertThat(sql.queryForObject("select count(*) from accounts where email='rollback@example.org'", Integer.class)).isZero();
        } finally {
            sql.execute("alter table wallets drop constraint simulate_failure");
        }
    }

    private com.fasterxml.jackson.databind.JsonNode login(String name) throws Exception {
        submit("register", name, "example-password").andExpect(status().isCreated());
        return mapper.readTree(submit("login", name, "example-password")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private ResultActions refresh(String token) throws Exception {
        return api.perform(post("/api/v1/auth/refresh").contentType("application/json")
                .content(mapper.writeValueAsString(java.util.Map.of("refreshToken",token))));
    }

    @Test void refreshRotationAndReplay() throws Exception {
        var first=login("rotation");
        String raw=first.get("refreshToken").asText();
        var next=mapper.readTree(refresh(raw).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(next.get("refreshToken").asText()).isNotEqualTo(raw);
        String bearer="Bearer "+next.get("accessToken").asText();
        wallet(bearer);
        refresh(raw).andExpect(status().isUnauthorized());
        api.perform(get("/api/v1/accounts/me").header("Authorization",bearer))
                .andExpect(status().isUnauthorized());
        refresh(next.get("refreshToken").asText()).andExpect(status().isUnauthorized());
    }

    @Test void signOutRevokesOnlyCurrentSession() throws Exception {
        var first=login("signout");
        String second=mapper.readTree(submit("login","signout","example-password")
                .andReturn().getResponse().getContentAsString()).get("accessToken").asText();
        String bearer="Bearer "+first.get("accessToken").asText();
        api.perform(post("/api/v1/auth/logout").header("Authorization",bearer)).andExpect(status().isNoContent());
        api.perform(get("/api/v1/accounts/me").header("Authorization",bearer)).andExpect(status().isUnauthorized());
        refresh(first.get("refreshToken").asText()).andExpect(status().isUnauthorized());
        wallet("Bearer "+second);
    }

    @Test void throttleUsesNormalizedEmail() throws Exception {
        for(int i=0;i<5;i++) submit("login","Unknown","bad-password-here")
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        submit("login","unknown","bad-password-here").andExpect(status().isTooManyRequests())
            .andExpect(header().string("Retry-After","60"));
        assertThat(sql.queryForObject("select count(*) from auth_events where event='AUTH_LIMITED'",Integer.class)).isPositive();
    }
}
