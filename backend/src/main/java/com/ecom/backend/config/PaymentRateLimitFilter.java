package com.ecom.backend.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class PaymentRateLimitFilter extends OncePerRequestFilter {
    private static final long WINDOW_MS = Duration.ofMinutes(15).toMillis();
    private final ConcurrentHashMap<String, Window> clients = new ConcurrentHashMap<>();
    private final ObjectMapper mapper;
    public PaymentRateLimitFilter(ObjectMapper mapper) { this.mapper = mapper; }
    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        String path=request.getRequestURI(); return !request.getMethod().equals("POST") || !(path.equals("/api/payments/create-order") || path.equals("/api/payments/verify"));
    }
    @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        long now=System.currentTimeMillis(); String ip=req.getRemoteAddr(); Window w=clients.compute(ip,(k,old)->old==null||now-old.start>=WINDOW_MS?new Window(now,1):new Window(old.start,old.count+1));
        long remaining=Math.max(0,30-w.count); long reset=Math.max(0,(w.start+WINDOW_MS-now+999)/1000);
        res.setHeader("RateLimit-Policy","30;w=900"); res.setHeader("RateLimit-Limit","30"); res.setHeader("RateLimit-Remaining",String.valueOf(remaining)); res.setHeader("RateLimit-Reset",String.valueOf(reset));
        if(w.count>30){res.setStatus(429);res.setContentType("application/json");mapper.writeValue(res.getOutputStream(),java.util.Map.of("message","Too many payment requests, please try again later."));return;} chain.doFilter(req,res);
    }
    private record Window(long start,int count) {}
}
