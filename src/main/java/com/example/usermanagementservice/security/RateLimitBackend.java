package com.example.usermanagementservice.security;

/**
 * Pluggable rate limit storage: in-JVM for single instance, Redis for replicas.
 */
public interface RateLimitBackend {

    boolean tryConsume(String clientKey);

    default void evictStaleClientsIfNeeded() {
        // no-op for Redis; in-memory implementations may override
    }

    /** For metrics; return -1 when not applicable (e.g. Redis). */
    default int approximateTrackedClients() {
        return -1;
    }
}
