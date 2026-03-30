package com.example.usermanagementservice.idempotency;

import java.util.Optional;
import java.util.concurrent.Callable;

public interface UserCreateIdempotencyStore {

    Optional<StoredUserCreateOutcome> get(String storageKey);

    /**
     * Persists outcome; implementations should merge so a successful create (201) is not
     * overwritten by a later duplicate (409) from concurrent retries.
     */
    void putWithMerge(String storageKey, StoredUserCreateOutcome outcome, long ttlSeconds);

    /**
     * Serializes all reads/writes for one logical idempotency key (in-process for Caffeine;
     * no-op for Redis where TTL + merge retries suffice).
     */
    <T> T withKeyLock(String storageKey, Callable<T> action) throws Exception;
}
