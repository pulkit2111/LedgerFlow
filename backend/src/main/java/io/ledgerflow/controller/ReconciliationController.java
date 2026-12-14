package io.ledgerflow.controller;

import io.ledgerflow.repository.ReconciliationRepository.Report;
import io.ledgerflow.service.ReconciliationService;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
public class ReconciliationController {
    private final ReconciliationService service;

    public ReconciliationController(ReconciliationService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/wallets/me/reconciliation")
    public Report check(@AuthenticationPrincipal Jwt jwt) {
        return service.check(UUID.fromString(jwt.getSubject()));
    }
}
