package io.ledgerflow.controller;

import io.ledgerflow.repository.PaymentRepository.Receipt;
import io.ledgerflow.service.PaymentService;
import io.ledgerflow.exception.PaymentDeclined;
import org.springframework.http.HttpStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class PaymentController {
    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    public record Deposit(@NotNull @Positive @Digits(integer=18, fraction=0) BigDecimal amountPaise) {}
    public record Transfer(@NotNull UUID recipientWalletId,
                           @NotNull @Positive @Digits(integer=18, fraction=0) BigDecimal amountPaise) {}

    public record PaymentError(int status, String code, String message) {}

    @ExceptionHandler(PaymentDeclined.class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    public PaymentError declined(PaymentDeclined failure) {
        return new PaymentError(422, failure.code(), failure.getMessage());
    }

    @PostMapping("/wallets/me/deposits")
    public Receipt deposit(@AuthenticationPrincipal Jwt jwt,
                           @RequestHeader("Idempotency-Key") UUID key,
                           @Valid @RequestBody Deposit body) {
        return service.deposit(UUID.fromString(jwt.getSubject()), key, body.amountPaise().longValueExact());
    }

    @PostMapping("/transfers")
    public Receipt transfer(@AuthenticationPrincipal Jwt jwt,
                            @RequestHeader("Idempotency-Key") UUID key,
                            @Valid @RequestBody Transfer body) {
        return service.transfer(UUID.fromString(jwt.getSubject()), key,
                body.recipientWalletId(), body.amountPaise().longValueExact());
    }
}
