package com.example.usermanagementservice.idempotency;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Callable;

public class RedisUserCreateIdempotencyStore implements UserCreateIdempotencyStore {

    private static final String KEY_PREFIX = "idem:create-user:";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public RedisUserCreateIdempotencyStore(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<StoredUserCreateOutcome> get(String storageKey) {
        String raw = redis.opsForValue().get(KEY_PREFIX + storageKey);
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(raw, StoredUserCreateOutcome.class));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    @Override
    public void putWithMerge(String storageKey, StoredUserCreateOutcome outcome, long ttlSeconds) {
        String redisKey = KEY_PREFIX + storageKey;
        for (int attempt = 0; attempt < 5; attempt++) {
            try {
                String raw = redis.opsForValue().get(redisKey);
                StoredUserCreateOutcome merged;
                if (raw == null || raw.isBlank()) {
                    merged = outcome;
                } else {
                    StoredUserCreateOutcome existing = objectMapper.readValue(raw, StoredUserCreateOutcome.class);
                    merged = merge(existing, outcome);
                }
                redis.opsForValue().set(redisKey, objectMapper.writeValueAsString(merged),
                        Duration.ofSeconds(Math.max(1, ttlSeconds)));
                return;
            } catch (Exception ignored) {
                // concurrent writers — retry
            }
        }
    }

    @Override
    public <T> T withKeyLock(String storageKey, Callable<T> action) throws Exception {
        return action.call();
    }

    private static StoredUserCreateOutcome merge(StoredUserCreateOutcome existing, StoredUserCreateOutcome incoming) {
        if (existing.httpStatus() == 201 || incoming.httpStatus() == 201) {
            if (existing.httpStatus() == 201) {
                return existing;
            }
            return incoming;
        }
        return existing;
    }
}
