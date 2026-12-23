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

/** Per-merchant rate limit; runs after ApiKeyAuthFilter. */
@Component
@Order(2)
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

    private final TokenBucketRateLimiter limiter;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // let CORS preflight requests through
        return "OPTIONS".equals(request.getMethod()) || !request.getRequestURI().startsWith("/v1/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Object merchantId = request.getAttribute(ApiKeyAuthFilter.MERCHANT_ID_ATTR);
        if (merchantId == null) {
            chain.doFilter(request, response);
            return;
        }
        TokenBucketRateLimiter.Decision decision = limiter.tryAcquire(merchantId.toString());
        response.setHeader("X-RateLimit-Limit", String.valueOf(limiter.capacity()));
        if (!decision.allowed()) {
            long retryAfterSeconds = Math.max(1, (decision.retryAfterMs() + 999) / 1000);
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"rate_limited\",\"message\":\"Too many requests\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
