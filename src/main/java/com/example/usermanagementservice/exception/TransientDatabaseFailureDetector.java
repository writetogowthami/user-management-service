package com.example.usermanagementservice.exception;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.CannotCreateTransactionException;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;

/**
 * Classifies failures that indicate the database (or pool) is temporarily unavailable,
 * as opposed to constraint violations or bad SQL.
 */
public final class TransientDatabaseFailureDetector {

    private TransientDatabaseFailureDetector() {
    }

    public static boolean isTransientDatabaseFailure(Throwable throwable) {
        if (throwable == null) {
            return false;
        }
        Throwable current = throwable;
        for (int depth = 0; current != null && depth < 20; depth++, current = current.getCause()) {
            if (isTransientLayer(current)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTransientLayer(Throwable current) {
        if (current instanceof CallNotPermittedException) {
            return true;
        }
        if (current instanceof TransientDataAccessException) {
            return true;
        }
        if (current instanceof CannotGetJdbcConnectionException) {
            return true;
        }
        if (current instanceof DataAccessResourceFailureException) {
            return true;
        }
        if (current instanceof CannotCreateTransactionException) {
            return true;
        }
        if (current instanceof QueryTimeoutException || current instanceof SQLTimeoutException) {
            return true;
        }
        if (current instanceof SQLTransientConnectionException) {
            return true;
        }
        if (current instanceof SQLNonTransientConnectionException) {
            return true;
        }
        if (current instanceof SocketTimeoutException || current instanceof ConnectException) {
            return true;
        }
        if (current instanceof SQLException sqlEx) {
            String state = sqlEx.getSQLState();
            if (state != null && (state.startsWith("08") || "53300".equals(state) || "57P01".equals(state))) {
                return true;
            }
        }
        return false;
    }
}
