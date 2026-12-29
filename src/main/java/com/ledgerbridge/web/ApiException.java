package com.ledgerbridge.web;

import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {
    public final HttpStatus status;
    public final String code;
    public ApiException(HttpStatus status, String code, String message) {
        super(message); this.status = status; this.code = code;
    }
    public static ApiException missing() { return new ApiException(HttpStatus.NOT_FOUND,"NOT_FOUND","Resource not found"); }
    public static ApiException forbidden() { return new ApiException(HttpStatus.FORBIDDEN,"FORBIDDEN","This role cannot perform the operation"); }
    public static ApiException conflict(String code, String message) { return new ApiException(HttpStatus.CONFLICT,code,message); }
    public static ApiException invalid(String message) { return new ApiException(HttpStatus.BAD_REQUEST,"INVALID_REQUEST",message); }
    public static ApiException unauthorized() { return new ApiException(HttpStatus.UNAUTHORIZED,"INVALID_CREDENTIALS","Invalid or expired credentials"); }
}
