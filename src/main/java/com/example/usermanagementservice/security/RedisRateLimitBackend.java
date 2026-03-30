package com.example.usermanagementservice.security;

import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;

/**
 * Fixed-window counter in Redis so limits survive restarts and apply across replicas.
 */
public class RedisRateLimitBackend implements RateLimitBackend {
    private final StringRedisTemplate redis;
    private final long capacity;
    private final long windowMinutes;

    public RedisRateLimitBackend(StringRedisTemplate redis, long capacity, long windowMinutes) {
        this.redis = redis;
        this.capacity = capacity;
        this.windowMinutes = Math.max(1, windowMinutes);
    }

    @Override
    public boolean tryConsume(String clientKey) {
        long windowMillis = windowMinutes * 60_000L;
        long windowIndex = System.currentTimeMillis() / windowMillis;
        String key = "rl:" + sanitize(clientKey) + ":" + windowIndex;
        Long count = redis.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redis.expire(key, Duration.ofMillis(windowMillis * 2));
        }
        return count != null && count <= capacity;
    }

    private static String sanitize(String clientKey) {
        if (clientKey == null || clientKey.isBlank()) {
            return "unknown";
        }
        return clientKey.replace(':', '_').replace('\n', '_').replace('\r', '_');
    }
}
