package io.ledgerflow.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class History {
    private History() {}

    public enum Type { DEPOSIT, TRANSFER, REFUND }
    public enum Status { PENDING, COMPLETED, FAILED }
    public enum Direction { CREDIT, DEBIT }

    public record Query(int page, int size, LocalDate from, LocalDate to,
                        Long minAmountPaise, Long maxAmountPaise, Type type,
                        Status status, Direction direction, String reference) {}

    public record Item(UUID transactionId, String reference, String type, String direction,
                       String senderName, String recipientName, String counterpartyName,
                       long amountPaise, String currency, String status, String failureCode,
                       OffsetDateTime createdAt, OffsetDateTime resolvedAt, UUID refundOf, UUID refundedBy) {}

    public record Page(List<Item> content, int page, int size, long totalElements, long totalPages) {}
    public record Entry(String side, String accountRef, long amountPaise, String currency) {}
    public record Profile(UUID walletId, String displayName, String handle) {}
}
