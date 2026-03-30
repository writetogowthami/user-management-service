package com.example.usermanagementservice.security;

import com.example.usermanagementservice.exception.ApiErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;

@Component
public class RateLimitingFilter extends OncePerRequestFilter {
    private final RateLimitBackend rateLimitBackend;
    private final Counter rateLimitExceededCounter;
    private final ObjectMapper objectMapper;
    private final boolean trustForwardedFor;

    public RateLimitingFilter(
            RateLimitBackend rateLimitBackend,
            MeterRegistry meterRegistry,
            ObjectMapper objectMapper,
            @org.springframework.beans.factory.annotation.Value("${app.rate-limit.trust-forwarded-for:false}")
            boolean trustForwardedFor
    ) {
        this.rateLimitBackend = rateLimitBackend;
        this.objectMapper = objectMapper;
        this.trustForwardedFor = trustForwardedFor;
        this.rateLimitExceededCounter = Counter.builder("app.security.rate_limit.exceeded")
                .description("Number of requests rejected by rate limiter")
                .register(meterRegistry);
        if (rateLimitBackend instanceof InMemoryRateLimitBackend inMemory) {
            Gauge.builder("app.security.rate_limit.active_clients", inMemory, InMemoryRateLimitBackend::approximateTrackedClients)
                    .description("Approximate clients tracked by in-memory rate limiter")
                    .register(meterRegistry);
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        rateLimitBackend.evictStaleClientsIfNeeded();
        String clientKey = resolveClientKey(request);

        if (rateLimitBackend.tryConsume(clientKey)) {
            filterChain.doFilter(request, response);
            return;
        }

        rateLimitExceededCounter.increment();
        writeError(response, 429, "rate limit exceeded");
    }

    private String resolveClientKey(HttpServletRequest request) {
        String remoteAddress = normalizeClientAddress(request.getRemoteAddr());
        if (!trustForwardedFor) {
            return remoteAddress;
        }
        String forwardedFor = request.getHeader("X-Forwarded-For");
        String forwardedAddress = extractFirstForwardedAddress(forwardedFor);
        if (forwardedAddress != null) {
            return forwardedAddress;
        }
        return remoteAddress;
    }

    private String normalizeClientAddress(String remoteAddress) {
        if (remoteAddress == null || remoteAddress.isBlank()) {
            return "unknown";
        }
        return remoteAddress;
    }

    private String extractFirstForwardedAddress(String forwardedForHeader) {
        if (forwardedForHeader == null || forwardedForHeader.isBlank()) {
            return null;
        }
        int firstCommaIndex = forwardedForHeader.indexOf(',');
        String firstHopAddress = firstCommaIndex >= 0
                ? forwardedForHeader.substring(0, firstCommaIndex)
                : forwardedForHeader;
        String normalizedAddress = firstHopAddress.trim();
        return normalizedAddress.isEmpty() ? null : normalizedAddress;
    }

    private void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        ApiErrorResponse body = new ApiErrorResponse(message, status, Instant.now());
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
