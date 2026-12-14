package io.ledgerflow.exception;

import org.springframework.http.HttpStatus;

public final class ApiProblem extends RuntimeException {
    public final HttpStatus status;
    public final String code;

    public ApiProblem(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static ApiProblem invalid(String message) {
        return new ApiProblem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", message);
    }

    public static ApiProblem missing() {
        return new ApiProblem(HttpStatus.NOT_FOUND, "TRANSACTION_NOT_FOUND", "Transaction not found");
    }
}
