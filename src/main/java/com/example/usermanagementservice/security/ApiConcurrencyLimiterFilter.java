package com.example.usermanagementservice.security;

import com.example.usermanagementservice.exception.ApiErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Rejects excess in-flight API work with 503 when the JVM is already saturated (backpressure).
 * Complements pool timeouts and bulkheads under slow-DB brownouts.
 */
@Component
public class ApiConcurrencyLimiterFilter extends OncePerRequestFilter {

    private final Semaphore semaphore;
    private final ObjectMapper objectMapper;
    private final AtomicInteger inFlight = new AtomicInteger(0);

    public ApiConcurrencyLimiterFilter(
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry,
            @Value("${app.backpressure.max-concurrent-api-requests:256}") int maxConcurrent
    ) {
        this.objectMapper = objectMapper;
        int cap = Math.max(8, maxConcurrent);
        this.semaphore = new Semaphore(cap, true);
        Gauge.builder("app.backpressure.api.in_flight", inFlight, AtomicInteger::get)
                .description("In-flight API requests subject to concurrency gate")
                .register(meterRegistry);
        Gauge.builder("app.backpressure.api.available_permits", semaphore, Semaphore::availablePermits)
                .description("Remaining API concurrency permits")
                .register(meterRegistry);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (!semaphore.tryAcquire()) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setContentType("application/json");
            response.setHeader("Retry-After", "5");
            ApiErrorResponse body = new ApiErrorResponse(
                    "too many concurrent requests", HttpServletResponse.SC_SERVICE_UNAVAILABLE, Instant.now());
            response.getWriter().write(objectMapper.writeValueAsString(body));
            return;
        }
        inFlight.incrementAndGet();
        try {
            filterChain.doFilter(request, response);
        } finally {
            inFlight.decrementAndGet();
            semaphore.release();
        }
    }
}
