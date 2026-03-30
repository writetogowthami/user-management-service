package com.example.usermanagementservice.security;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Token-bucket style limiter backed by a bounded in-memory map (single instance).
 */
public class InMemoryRateLimitBackend implements RateLimitBackend {
    private static final long MILLIS_PER_MINUTE = 60_000L;
    private static final long STALE_WINDOW_MULTIPLIER = 2L;

    private final Map<String, WindowCounter> counters = new ConcurrentHashMap<>();
    private final long capacity;
    private final long refillTokens;
    private final long windowMinutes;
    private final long evictionCheckIntervalMs;
    private final int maxClients;
    private volatile long lastEvictionCheckMs;

    public InMemoryRateLimitBackend(
            long capacity,
            long refillTokens,
            long windowMinutes,
            long evictionCheckIntervalMs,
            int maxClients
    ) {
        this.capacity = requirePositive(capacity, "app.rate-limit.capacity");
        this.refillTokens = requirePositive(refillTokens, "app.rate-limit.refill-tokens");
        this.windowMinutes = requirePositive(windowMinutes, "app.rate-limit.refill-minutes");
        this.evictionCheckIntervalMs = requirePositive(evictionCheckIntervalMs, "app.rate-limit.eviction-check-interval-ms");
        this.maxClients = requirePositive(maxClients, "app.rate-limit.max-clients");
        this.lastEvictionCheckMs = System.currentTimeMillis();
    }

    private static long requirePositive(long value, String propertyName) {
        if (value <= 0) {
            throw new IllegalArgumentException(propertyName + " must be > 0");
        }
        return value;
    }

    private static int requirePositive(int value, String propertyName) {
        if (value <= 0) {
            throw new IllegalArgumentException(propertyName + " must be > 0");
        }
        return value;
    }

    @Override
    public void evictStaleClientsIfNeeded() {
        if (counters.size() <= maxClients) {
            return;
        }
        long currentTimeMillis = System.currentTimeMillis();
        if (currentTimeMillis - lastEvictionCheckMs < evictionCheckIntervalMs) {
            return;
        }
        lastEvictionCheckMs = currentTimeMillis;
        long staleThresholdMillis = safeMultiplyOrMax(
                safeMultiplyOrMax(windowMinutes, MILLIS_PER_MINUTE),
                STALE_WINDOW_MULTIPLIER
        );
        counters.entrySet().removeIf(entry ->
                currentTimeMillis - entry.getValue().getLastSeenMs() > staleThresholdMillis);
    }

    @Override
    public boolean tryConsume(String clientKey) {
        WindowCounter counter = counters.computeIfAbsent(clientKey, unused -> new WindowCounter());
        return counter.tryConsume(capacity, refillTokens, windowMinutes);
    }

    @Override
    public int approximateTrackedClients() {
        return counters.size();
    }

    private static long safeMultiplyOrMax(long left, long right) {
        try {
            return Math.multiplyExact(left, right);
        } catch (ArithmeticException ex) {
            return Long.MAX_VALUE;
        }
    }

    private static class WindowCounter {
        private double tokens = 0;
        private long lastRefillMs = System.currentTimeMillis();
        private volatile long lastSeenMs = System.currentTimeMillis();

        synchronized boolean tryConsume(long capacity, long refillTokens, long refillMinutes) {
            long currentTimeMillis = System.currentTimeMillis();
            lastSeenMs = currentTimeMillis;

            if (tokens == 0) {
                tokens = capacity;
            }

            long refillWindowMillis = safeMultiplyOrMax(refillMinutes, MILLIS_PER_MINUTE);
            refillWindowMillis = Math.max(refillWindowMillis, 1);
            double refillRatePerMillisecond = refillTokens / (double) refillWindowMillis;
            long elapsedMillis = Math.max(currentTimeMillis - lastRefillMs, 0);
            tokens = Math.min(capacity, tokens + (elapsedMillis * refillRatePerMillisecond));
            lastRefillMs = currentTimeMillis;

            if (tokens < 1.0d) {
                return false;
            }
            tokens -= 1.0d;
            return true;
        }

        long getLastSeenMs() {
            return lastSeenMs;
        }

        private static long safeMultiplyOrMax(long left, long right) {
            try {
                return Math.multiplyExact(left, right);
            } catch (ArithmeticException ex) {
                return Long.MAX_VALUE;
            }
        }
    }
}
