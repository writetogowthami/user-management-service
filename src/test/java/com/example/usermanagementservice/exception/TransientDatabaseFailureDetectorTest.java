package com.example.usermanagementservice.exception;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransientDatabaseFailureDetectorTest {

    @Test
    void detectsTransientSpringDataAccess() {
        assertTrue(TransientDatabaseFailureDetector.isTransientDatabaseFailure(
                new TransientDataAccessResourceException("x", new SQLException("conn", "08001"))));
    }

    @Test
    void detectsCannotGetConnection() {
        assertTrue(TransientDatabaseFailureDetector.isTransientDatabaseFailure(
                new CannotGetJdbcConnectionException("pool exhausted", new SQLException("refused", "08001"))));
    }

    @Test
    void detectsCircuitOpen() {
        assertTrue(TransientDatabaseFailureDetector.isTransientDatabaseFailure(
                CallNotPermittedException.createCallNotPermittedException(
                        io.github.resilience4j.circuitbreaker.CircuitBreaker.ofDefaults("userDb"))));
    }

    @Test
    void detectsWrappedCause() {
        Exception root = new SQLException("timeout", "08006");
        Exception mid = new RuntimeException(root);
        assertTrue(TransientDatabaseFailureDetector.isTransientDatabaseFailure(mid));
    }

    @Test
    void nonTransientBusinessFailureNotDetected() {
        assertFalse(TransientDatabaseFailureDetector.isTransientDatabaseFailure(
                new IllegalStateException("logic bug")));
    }
}
