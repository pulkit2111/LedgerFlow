package io.ledgerflow.controller;

import io.ledgerflow.service.*;
import io.ledgerflow.exception.ApiProblem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
public class AccountController {
    private final AccountService service;
    private final SessionService sessions;

    AccountController(AccountService service, SessionService sessions) {
        this.service=service;
        this.sessions=sessions;
    }

    record Credentials(@Email @NotBlank @Size(max=254) String email,
                       @NotBlank @Size(min=12,max=128) String password) {
        @Override public String toString() { return "Credentials[redacted]"; }
    }

    record Refresh(@NotBlank @Pattern(regexp="[A-Za-z0-9_-]{43}") String refreshToken) {
        @Override public String toString() { return "Refresh[redacted]"; }
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    AccountService.Profile register(@Valid @RequestBody Credentials input) {
        sessions.limit("register",input.email());
        var profile=service.register(input.email(),input.password());
        sessions.audit(profile.id(),"REGISTER");
        return profile;
    }

    @PostMapping("/auth/login")
    SessionService.Tokens login(@Valid @RequestBody Credentials input) {
        sessions.limit("login",input.email());
        try {
            return sessions.start(service.authenticate(input.email(),input.password()));
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode().value()!=401) throw ex;
            sessions.audit(null,"LOGIN_FAILED");
            throw new ApiProblem(HttpStatus.UNAUTHORIZED,"INVALID_CREDENTIALS","Check your email and password.");
        }
    }

    @PostMapping("/auth/refresh")
    SessionService.Tokens refresh(@Valid @RequestBody Refresh input) {
        return sessions.rotate(input.refreshToken()).orElseThrow(() ->
                new ApiProblem(HttpStatus.UNAUTHORIZED,"SESSION_EXPIRED","Please sign in again."));
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@AuthenticationPrincipal Jwt jwt) { sessions.logout(jwt); }

    @GetMapping("/accounts/me")
    AccountService.Profile me(@AuthenticationPrincipal Jwt jwt) {
        return service.profile(UUID.fromString(jwt.getSubject()));
    }
}
