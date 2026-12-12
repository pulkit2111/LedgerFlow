package io.ledgerflow.controller;

import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import io.ledgerflow.service.WalletService;

@RestController
public class WalletController {
    private final WalletService wallets;

    WalletController(WalletService wallets) {
        this.wallets = wallets;
    }

    @GetMapping("/api/v1/wallets/me")
    WalletService.Balance mine(@AuthenticationPrincipal Jwt jwt) {
        return wallets.balance(UUID.fromString(jwt.getSubject()));
    }
}
