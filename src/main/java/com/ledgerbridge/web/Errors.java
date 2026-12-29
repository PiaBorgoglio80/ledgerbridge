package com.ledgerbridge.web;

import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingRequestHeaderException;

@RestControllerAdvice
public class Errors {
    public record ErrorBody(String code, String message) {}
    @ExceptionHandler(ApiException.class)
    ResponseEntity<ErrorBody> business(ApiException ex) {
        return ResponseEntity.status(ex.status).body(new ErrorBody(ex.code,ex.getMessage()));
    }
    @ExceptionHandler({MethodArgumentNotValidException.class,HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class,MissingRequestHeaderException.class})
    ResponseEntity<ErrorBody> validation(Exception ex) {
        return ResponseEntity.badRequest().body(new ErrorBody("INVALID_REQUEST","Check the request fields and required headers"));
    }
}
