package io.ledgerflow.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.web.util.WebUtils;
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

    @PostMapping(value="/auth/login", headers="X-LedgerFlow!=browser")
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

    @PostMapping(value="/auth/refresh", headers="X-LedgerFlow!=browser")
    SessionService.Tokens refresh(@Valid @RequestBody Refresh input) {
        return sessions.rotate(input.refreshToken()).orElseThrow(() ->
                new ApiProblem(HttpStatus.UNAUTHORIZED,"SESSION_EXPIRED","Please sign in again."));
    }

    @PostMapping(value="/auth/logout", headers="X-LedgerFlow!=browser")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@AuthenticationPrincipal Jwt jwt) { sessions.logout(jwt); }

    @GetMapping("/accounts/me")
    AccountService.Profile me(@AuthenticationPrincipal Jwt jwt) {
        return service.profile(UUID.fromString(jwt.getSubject()));
    }

    // A per-tab identifier selects the cookie. Only the HttpOnly cookie carries the grant.
    record BrowserAccess(String accessToken, int expiresIn, String tab) {
        @Override public String toString() { return "BrowserAccess[redacted]"; }
    }

    @Value("${ledgerflow.browser.secure:true}")
    private boolean secure;

    private void checkBrowser(HttpServletRequest request) {
        String site = request.getHeader("Sec-Fetch-Site");
        if (site != null && !"same-origin".equals(site)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    private void cookie(HttpServletResponse response, UUID tab, String grant) {
        var cookie = ResponseCookie.from("lf_refresh_" + tab, grant)
                .httpOnly(true).secure(secure).sameSite("Strict")
                .path("/api/v1/auth").maxAge(grant.isEmpty() ? 0 : 28800).build();
        response.addHeader("Set-Cookie", cookie.toString());
        response.setHeader("Cache-Control", "no-store");
    }

    private BrowserAccess browserTokens(SessionService.Tokens tokens, UUID tab,
                                        HttpServletResponse response) {
        cookie(response, tab, tokens.refreshToken());
        return new BrowserAccess(tokens.accessToken(), tokens.expiresIn(), tab.toString());
    }

    @PostMapping(value="/auth/login", headers="X-LedgerFlow=browser")
    BrowserAccess browserLogin(@Valid @RequestBody Credentials input,
                               HttpServletRequest request, HttpServletResponse response) {
        checkBrowser(request);
        return browserTokens(login(input), UUID.randomUUID(), response);
    }

    @PostMapping(value="/auth/refresh", headers="X-LedgerFlow=browser")
    BrowserAccess browserRefresh(@RequestHeader("X-LF-Tab") UUID tab,
                                 HttpServletRequest request, HttpServletResponse response) {
        checkBrowser(request);
        var grant = WebUtils.getCookie(request, "lf_refresh_" + tab);
        if (grant != null && grant.getValue().matches("[A-Za-z0-9_-]{43}")) {
            var tokens = sessions.rotate(grant.getValue());
            if (tokens.isPresent()) return browserTokens(tokens.get(), tab, response);
        }
        cookie(response, tab, "");
        throw new ApiProblem(HttpStatus.UNAUTHORIZED,"SESSION_EXPIRED","Please sign in again.");
    }

    @PostMapping(value="/auth/logout", headers="X-LedgerFlow=browser")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void browserLogout(@AuthenticationPrincipal Jwt jwt, @RequestHeader("X-LF-Tab") UUID tab,
                       HttpServletRequest request, HttpServletResponse response) {
        checkBrowser(request);
        sessions.logout(jwt);
        cookie(response, tab, "");
    }
}
