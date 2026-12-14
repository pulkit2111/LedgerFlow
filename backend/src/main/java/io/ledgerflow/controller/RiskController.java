package io.ledgerflow.controller;

import io.ledgerflow.service.RiskService;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
public class RiskController {
    private final RiskService risk;
    public RiskController(RiskService risk) { this.risk=risk; }

    @GetMapping("/api/v1/risk/me")
    public RiskService.Summary summary(@AuthenticationPrincipal Jwt jwt) {
        return risk.summary(UUID.fromString(jwt.getSubject()));
    }
}
