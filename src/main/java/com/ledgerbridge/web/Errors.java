package com.ledgerbridge.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingRequestHeaderException;

@RestControllerAdvice
public class Errors {
    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> business(ApiException ex,HttpServletRequest request) {
        return ResponseEntity.status(ex.status).body(ApiError.of(request,ex.code,ex.getMessage()));
    }
    @ExceptionHandler({MethodArgumentNotValidException.class,HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class,MissingRequestHeaderException.class})
    ResponseEntity<ApiError> validation(Exception ex,HttpServletRequest request) {
        return ResponseEntity.badRequest().body(ApiError.of(request,"INVALID_REQUEST","Check the request fields and required headers"));
    }
}
