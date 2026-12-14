package io.ledgerflow.controller;

import io.ledgerflow.dto.History.Profile;
import io.ledgerflow.service.RecipientService;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class RecipientController {
    private final RecipientService recipients;

    public RecipientController(RecipientService recipients) {
        this.recipients = recipients;
    }

    public record ProfileInput(String displayName, String handle) {}

    @GetMapping("/accounts/me/profile")
    public Profile mine(@AuthenticationPrincipal Jwt jwt) {
        return recipients.mine(UUID.fromString(jwt.getSubject()));
    }

    @PutMapping("/accounts/me/profile")
    public Profile save(@AuthenticationPrincipal Jwt jwt, @RequestBody ProfileInput body) {
        return recipients.save(UUID.fromString(jwt.getSubject()),body.displayName(),body.handle());
    }

    @GetMapping("/recipients/resolve")
    public Profile resolve(@AuthenticationPrincipal Jwt jwt, @RequestParam String handle) {
        return recipients.resolve(UUID.fromString(jwt.getSubject()),handle);
    }
}
