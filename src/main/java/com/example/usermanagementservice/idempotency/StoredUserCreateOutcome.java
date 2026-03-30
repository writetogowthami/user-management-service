package com.example.usermanagementservice.idempotency;

/**
 * Cached HTTP outcome for a create-user idempotency key + payload fingerprint.
 */
public record StoredUserCreateOutcome(String fingerprintSha256, int httpStatus, String responseBodyJson) {
}
