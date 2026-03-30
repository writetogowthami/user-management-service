package com.example.usermanagementservice.idempotency;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;

public class CaffeineUserCreateIdempotencyStore implements UserCreateIdempotencyStore {

    private final Cache<String, StoredUserCreateOutcome> cache;
    private final ConcurrentHashMap<String, Object> stripes = new ConcurrentHashMap<>();

    public CaffeineUserCreateIdempotencyStore(long maxEntries, long ttlSeconds) {
        this.cache = Caffeine.newBuilder()
                .executor(Runnable::run)
                .maximumSize(Math.max(1, maxEntries))
                .expireAfterWrite(Duration.ofSeconds(Math.max(1, ttlSeconds)))
                .build();
    }

    @Override
    public Optional<StoredUserCreateOutcome> get(String storageKey) {
        return Optional.ofNullable(cache.getIfPresent(storageKey));
    }

    @Override
    public void putWithMerge(String storageKey, StoredUserCreateOutcome outcome, long ttlSeconds) {
        StoredUserCreateOutcome existing = cache.getIfPresent(storageKey);
        cache.put(storageKey, merge(existing, outcome));
    }

    @Override
    public <T> T withKeyLock(String storageKey, Callable<T> action) throws Exception {
        Object lock = stripes.computeIfAbsent(storageKey, k -> new Object());
        synchronized (lock) {
            return action.call();
        }
    }

    private static StoredUserCreateOutcome merge(StoredUserCreateOutcome existing, StoredUserCreateOutcome incoming) {
        if (existing == null) {
            return incoming;
        }
        if (existing.httpStatus() == 201 || incoming.httpStatus() == 201) {
            if (existing.httpStatus() == 201) {
                return existing;
            }
            return incoming;
        }
        return existing;
    }
}
