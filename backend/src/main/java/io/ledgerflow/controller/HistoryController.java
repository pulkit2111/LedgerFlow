package io.ledgerflow.controller;

import io.ledgerflow.dto.History.*;
import io.ledgerflow.service.HistoryService;
import java.time.LocalDate;
import io.ledgerflow.service.ReceiptEntriesService;
import org.springframework.http.ResponseEntity;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/transactions")
public class HistoryController {
    private final HistoryService history;

    private final ReceiptEntriesService receipts;

    public HistoryController(HistoryService history, ReceiptEntriesService receipts) {
        this.receipts = receipts;
        this.history = history;
    }

    @GetMapping
    public Page page(@AuthenticationPrincipal Jwt jwt,
                     @RequestParam(defaultValue = "0") int page,
                     @RequestParam(defaultValue = "20") int size,
                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                     @RequestParam(required = false) Long minAmountPaise,
                     @RequestParam(required = false) Long maxAmountPaise,
                     @RequestParam(required = false) Type type,
                     @RequestParam(required = false) Status status,
                     @RequestParam(required = false) Direction direction,
                     @RequestParam(required = false) String reference) {
        return history.page(UUID.fromString(jwt.getSubject()), new Query(page,size,from,to,
                minAmountPaise,maxAmountPaise,type,status,direction,reference));
    }

    @GetMapping("/{id}")
    public Item detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return history.detail(UUID.fromString(jwt.getSubject()),id);
    }

    @GetMapping("/{id}/entries")
    public ResponseEntity<?> entries(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        var result = receipts.read(UUID.fromString(jwt.getSubject()), id);
        if (result.retryAfter() > 0) {
            return ResponseEntity.status(429)
                    .header("Retry-After", Long.toString(result.retryAfter()))
                    .body(new ApiProblemHandler.ErrorBody(429, "RATE_LIMITED", "Too many receipt reads. Try again shortly."));
        }
        return ResponseEntity.ok().header("X-Cache", result.cache()).body(result.entries());
    }

    @GetMapping("/by-request/{key}")
    public Item byKey(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID key) {
        return history.byKey(UUID.fromString(jwt.getSubject()),key);
    }
}
