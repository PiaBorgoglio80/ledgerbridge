package com.ledgerbridge.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

public record ApiError(String code, String message, String requestId) {
    public static ApiError of(HttpServletRequest request,String code,String message) {
        return new ApiError(code,message,(String)request.getAttribute("ledgerbridge.requestId"));
    }
    public static void write(ObjectMapper json,HttpServletRequest req,HttpServletResponse res,int status,String code,String message) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.setHeader("Cache-Control","no-store");
        json.writeValue(res.getOutputStream(),of(req,code,message));
    }
}
