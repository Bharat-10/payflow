package com.bharat.payflow.payment.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/** Bearer API key auth for /v1/**. */
@Component
@Order(1)
@RequiredArgsConstructor
public class ApiKeyAuthFilter extends OncePerRequestFilter {

    public static final String MERCHANT_ID_ATTR = "merchantId";
    private final ApiKeyVerifier verifier;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // let CORS preflight requests through
        return "OPTIONS".equals(request.getMethod()) || !request.getRequestURI().startsWith("/v1/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        String key = header != null && header.startsWith("Bearer ") ? header.substring(7).trim() : null;
        Optional<String> merchantId;
        try {
            merchantId = verifier.verify(key);
        } catch (RuntimeException e) {
            response.setStatus(503);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"auth_unavailable\",\"message\":\"Could not verify API key\"}");
            return;
        }
        if (merchantId.isEmpty()) {
            response.setStatus(401);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"unauthorized\",\"message\":\"Missing or invalid API key\"}");
            return;
        }
        request.setAttribute(MERCHANT_ID_ATTR, merchantId.get());
        chain.doFilter(request, response);
    }
}
