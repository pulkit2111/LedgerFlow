package io.ledgerflow.controller;

import io.ledgerflow.exception.ApiProblem;
import io.ledgerflow.exception.PaymentDeclined;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiProblemHandler {
    public record ErrorBody(int status, String code, String message) {}

    @ExceptionHandler(ApiProblem.class)
    public ResponseEntity<ErrorBody> problem(ApiProblem ex) {
        var response=ResponseEntity.status(ex.status);
        if (ex.status.value()==429) response.header("Retry-After","60");
        return response.body(new ErrorBody(ex.status.value(),ex.code,ex.getMessage()));
    }

    @ExceptionHandler(PaymentDeclined.class)
    public ResponseEntity<ErrorBody> declined(PaymentDeclined ex) {
        return ResponseEntity.status(422).body(new ErrorBody(422,ex.code(),ex.getMessage()));
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingRequestHeaderException.class,
            MissingServletRequestParameterException.class, HttpMessageNotReadableException.class,
            MethodArgumentNotValidException.class})
    public ResponseEntity<ErrorBody> invalid() {
        return problem(ApiProblem.invalid("Check the required headers, parameters and request body"));
    }

    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<ErrorBody> status(org.springframework.web.server.ResponseStatusException ex) {
        int status=ex.getStatusCode().value();
        return ResponseEntity.status(status).body(status==409
            ? new ErrorBody(status,"CONFLICT","This request conflicts with an existing record.")
            : new ErrorBody(status,"REQUEST_REJECTED","The request could not be completed."));
    }
}
