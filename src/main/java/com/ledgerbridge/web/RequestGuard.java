package com.ledgerbridge.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Applies before authentication: bounded request bodies, admission budgets and correlation IDs. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE+10)
public final class RequestGuard extends OncePerRequestFilter {
    private static final int MAX_BODY=8192;
    private final ObjectMapper json;
    private final WindowBudget logins,demos;
    public RequestGuard(ObjectMapper json,@Value("${ledgerbridge.login-budget:30}") int loginBudget,
                        @Value("${ledgerbridge.demo-request-budget:24}") int demoBudget) {
        this.json=json;
        this.logins=new WindowBudget(Clock.systemUTC(),Duration.ofMinutes(1),loginBudget);
        this.demos=new WindowBudget(Clock.systemUTC(),Duration.ofMinutes(1),demoBudget);
    }
    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain) throws ServletException,IOException {
        String id=UUID.randomUUID().toString();
        req.setAttribute("ledgerbridge.requestId",id);
        res.setHeader("X-Request-Id",id);
        MDC.put("requestId",id);
        try {
            String path=req.getServletPath();
            // Mock requests and unusual servlet mappings can have an empty servlet path.
            if(path.isEmpty())path=req.getRequestURI();
            if("POST".equals(req.getMethod())&&path.startsWith("/api/")) {
                if(req.getContentLengthLong()>MAX_BODY) { tooLarge(req,res);return; }
                byte[] bytes=req.getInputStream().readNBytes(MAX_BODY+1);
                if(bytes.length>MAX_BODY) { tooLarge(req,res);return; }
                if(bytes.length>0&&(req.getContentType()==null||!req.getContentType().toLowerCase(java.util.Locale.ROOT).split(";",2)[0].trim().equals("application/json"))) {
                    ApiError.write(json,req,res,415,"UNSUPPORTED_MEDIA_TYPE","Use application/json");return;
                }
                WindowBudget budget=path.equals("/api/auth/login")?logins:path.equals("/api/demo/sessions")?demos:null;
                if(budget!=null&&!budget.take()) {
                    res.setHeader("Retry-After","60");
                    ApiError.write(json,req,res,429,"RATE_LIMITED","Request budget reached; retry later");return;
                }
                chain.doFilter(new CachedBody(req,bytes),res);
            } else chain.doFilter(req,res);
        } finally { MDC.remove("requestId"); }
    }
    private void tooLarge(HttpServletRequest req,HttpServletResponse res) throws IOException {
        ApiError.write(json,req,res,413,"PAYLOAD_TOO_LARGE","Request body exceeds 8 KiB");
    }
    private static final class CachedBody extends HttpServletRequestWrapper {
        private final byte[] bytes;
        CachedBody(HttpServletRequest req,byte[] bytes){super(req);this.bytes=bytes;}
        @Override public ServletInputStream getInputStream() {
            ByteArrayInputStream in=new ByteArrayInputStream(bytes);
            return new ServletInputStream(){
                @Override public int read(){return in.read();}
                @Override public int read(byte[] b,int off,int len){return in.read(b,off,len);}
                @Override public boolean isFinished(){return in.available()==0;}
                @Override public boolean isReady(){return true;}
                @Override public void setReadListener(ReadListener listener){throw new UnsupportedOperationException("Synchronous MVC requests only");}
            };
        }
        @Override public BufferedReader getReader(){return new BufferedReader(new InputStreamReader(getInputStream(),StandardCharsets.UTF_8));}
    }
}
