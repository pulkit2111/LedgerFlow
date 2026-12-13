package io.ledgerflow.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.web.bind.annotation.*;

import io.ledgerflow.service.AccountService;

@RestController
@RequestMapping("/api/v1")
public class AccountController {
    private final AccountService service;
    private final JwtEncoder encoder;

    AccountController(AccountService service, JwtEncoder encoder) {
        this.service = service;
        this.encoder = encoder;
    }

    record Credentials(@Email @NotBlank @Size(max = 254) String email,
                       @NotBlank @Size(min = 12, max = 128) String password) {}
    record Token(String accessToken, String tokenType, int expiresIn) {}

    // Handle validation locally so rejected passwords never appear in MVC error logs.
    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    void invalidCredentials() {}

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    AccountService.Profile register(@Valid @RequestBody Credentials input) {
        return service.register(input.email(), input.password());
    }

    @PostMapping("/auth/login")
    Token login(@Valid @RequestBody Credentials input) {
        UUID id = service.authenticate(input.email(), input.password());
        Instant now = Instant.now();
        int lifetime = 900;
        var claims = JwtClaimsSet.builder().issuer("ledgerflow").subject(id.toString())
                .issuedAt(now).expiresAt(now.plusSeconds(lifetime)).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return new Token(encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue(),
                "Bearer", lifetime);
    }

    @GetMapping("/accounts/me")
    AccountService.Profile me(@AuthenticationPrincipal Jwt jwt) {
        return service.profile(UUID.fromString(jwt.getSubject()));
    }
}
