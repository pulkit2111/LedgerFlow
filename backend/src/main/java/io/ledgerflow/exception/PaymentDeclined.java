package io.ledgerflow.exception;

public final class PaymentDeclined extends RuntimeException {
    public enum Reason {
        DAILY_TRANSFER_LIMIT("Daily transfer limit exceeded. Try a smaller amount or wait until midnight IST."),
        TRANSFER_FREQUENCY_LIMIT("Too many transfers. Wait one minute before trying again."),
        ALREADY_REFUNDED("Transfer already refunded"),
        INSUFFICIENT_FUNDS("Insufficient funds"),
        BALANCE_LIMIT_EXCEEDED("Balance limit exceeded");

        private final String message;

        Reason(String message) {
            this.message = message;
        }
    }

    private final Reason reason;

    public PaymentDeclined(Reason reason) {
        super(reason.message);
        this.reason = reason;
    }

    public String code() {
        return reason.name();
    }
}
