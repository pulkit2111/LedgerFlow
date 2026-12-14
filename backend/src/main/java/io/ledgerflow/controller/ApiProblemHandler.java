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

@RestControllerAdvice(assignableTypes = {PaymentController.class, HistoryController.class, RecipientController.class})
public class ApiProblemHandler {
    public record ErrorBody(int status, String code, String message) {}

    @ExceptionHandler(ApiProblem.class)
    public ResponseEntity<ErrorBody> problem(ApiProblem ex) {
        return ResponseEntity.status(ex.status).body(new ErrorBody(ex.status.value(),ex.code,ex.getMessage()));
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
}
