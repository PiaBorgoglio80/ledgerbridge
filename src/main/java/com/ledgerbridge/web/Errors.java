package com.ledgerbridge.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.TransactionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingRequestHeaderException;

@RestControllerAdvice
public class Errors {
    private static final Logger LOG = LoggerFactory.getLogger(Errors.class);
    @ExceptionHandler({DataAccessResourceFailureException.class, TransientDataAccessException.class, TransactionException.class})
    ResponseEntity<ApiError> unavailable(Exception ex, HttpServletRequest request) {
        LOG.warn("database_unavailable type={}", ex.getClass().getSimpleName());
        return ResponseEntity.status(503).contentType(MediaType.APPLICATION_JSON).header("Retry-After", "3")
            .body(ApiError.of(request, "SERVICE_UNAVAILABLE", "Database temporarily unavailable; retry using the original operation key"));
    }
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ApiError> databaseError(DataAccessException ex, HttpServletRequest request) {
        LOG.error("database_operation_failed type={}", ex.getClass().getSimpleName());
        return ResponseEntity.status(500).contentType(MediaType.APPLICATION_JSON).body(ApiError.of(request, "INTERNAL_ERROR", "Operation could not be confirmed; retry using the original operation key"));
    }
    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> business(ApiException ex,HttpServletRequest request) {
        return ResponseEntity.status(ex.status).contentType(MediaType.APPLICATION_JSON).body(ApiError.of(request,ex.code,ex.getMessage()));
    }
    @ExceptionHandler({MethodArgumentNotValidException.class,HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class,MissingRequestHeaderException.class})
    ResponseEntity<ApiError> validation(Exception ex,HttpServletRequest request) {
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON).body(ApiError.of(request,"INVALID_REQUEST","Check the request fields and required headers"));
    }
}
