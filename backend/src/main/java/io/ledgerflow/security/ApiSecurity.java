package io.ledgerflow.security;

import io.ledgerflow.repository.SessionRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods=false)
public class ApiSecurity {
    @Bean
    @Order(2)
    SecurityFilterChain sessionApi(HttpSecurity http, JwtDecoder decoder, SessionRepository sessions) throws Exception {
        JwtDecoder checked=token -> {
            Jwt jwt=decoder.decode(token);
            try {
                if (jwt.getExpiresAt()!=null && jwt.getExpiresAt().isAfter(Instant.now())
                        && sessions.active(UUID.fromString(jwt.getClaimAsString("sid")),
                                           UUID.fromString(jwt.getSubject()))) return jwt;
            } catch (IllegalArgumentException | NullPointerException malformed) {
                throw new BadJwtException("Invalid session");
            }
            throw new BadJwtException("Inactive session");
        };
        org.springframework.security.web.AuthenticationEntryPoint unauthorized=(req,res,ex)->{
            res.setStatus(401);
            res.setHeader("WWW-Authenticate","Bearer");
            res.setContentType("application/json");
            res.getWriter().write("{\"status\":401,\"code\":\"UNAUTHORIZED\",\"message\":\"Please sign in again.\"}");
        };
        // Protected API calls require bearer tokens. Browser refresh also requires a custom header and same-site cookie.
        return http.securityMatcher("/api/**")
            .csrf(csrf->csrf.disable())
            .sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a->a.requestMatchers(HttpMethod.POST,"/api/v1/auth/register",
                "/api/v1/auth/login","/api/v1/auth/refresh").permitAll().anyRequest().authenticated())
            .exceptionHandling(e->e.authenticationEntryPoint(unauthorized))
            .oauth2ResourceServer(o->o.authenticationEntryPoint(unauthorized).jwt(j->j.decoder(checked)))
            .build();
    }

    @Bean
    @Order(3)
    @Profile("demo")
    SecurityFilterChain site(HttpSecurity http) throws Exception {
        return http.securityMatcher("/","/index.html","/assets/**","/fonts/**","/actuator/health")
            .authorizeHttpRequests(a->a.anyRequest().permitAll()).build();
    }

    @Bean
    @Order(4)
    @Profile("docs & !demo")
    SecurityFilterChain documentation(HttpSecurity http) throws Exception {
        return http.securityMatcher("/v3/api-docs/**","/swagger-ui/**","/swagger-ui.html")
                .authorizeHttpRequests(a->a.anyRequest().permitAll()).build();
    }
}
