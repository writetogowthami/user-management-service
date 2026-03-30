package com.example.usermanagementservice.exception;

/**
 * Same {@code Idempotency-Key} was reused with a different request body.
 */
public class IdempotencyPayloadConflictException extends RuntimeException {

    public IdempotencyPayloadConflictException() {
        super("idempotency key already used with a different request payload");
    }
}
