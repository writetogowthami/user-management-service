package com.example.usermanagementservice.idempotency;

import com.example.usermanagementservice.dto.user.CreateUserRequest;
import com.example.usermanagementservice.dto.user.MessageResponse;
import com.example.usermanagementservice.exception.ApiErrorResponse;
import com.example.usermanagementservice.exception.DuplicateEmailException;
import com.example.usermanagementservice.exception.IdempotencyPayloadConflictException;
import com.example.usermanagementservice.mapper.UserMapper;
import com.example.usermanagementservice.model.User;
import com.example.usermanagementservice.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class CreateUserIdempotencyService {

    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;

    private final UserService userService;
    private final UserMapper userMapper;
    private final ObjectMapper objectMapper;
    private final UserCreateIdempotencyStore store;
    private final boolean enabled;
    private final long ttlSeconds;

    public CreateUserIdempotencyService(
            UserService userService,
            UserMapper userMapper,
            ObjectMapper objectMapper,
            UserCreateIdempotencyStore store,
            @Value("${app.idempotency.create-user.enabled:true}") boolean enabled,
            @Value("${app.idempotency.create-user.ttl-seconds:86400}") long ttlSeconds
    ) {
        this.userService = userService;
        this.userMapper = userMapper;
        this.objectMapper = objectMapper;
        this.store = store;
        this.enabled = enabled;
        this.ttlSeconds = Math.max(60, ttlSeconds);
    }

    public ResponseEntity<?> createUser(String idempotencyKeyHeader, CreateUserRequest request) throws Exception {
        if (!enabled || idempotencyKeyHeader == null || idempotencyKeyHeader.isBlank()) {
            return executeCreate(request);
        }
        String trimmedKey = idempotencyKeyHeader.trim();
        if (trimmedKey.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new IllegalArgumentException("Idempotency-Key too long (max " + MAX_IDEMPOTENCY_KEY_LENGTH + " chars)");
        }
        String storageKey = sha256Hex(trimmedKey.toLowerCase(Locale.ROOT));
        String fingerprint = CreateUserFingerprint.sha256Hex(request);

        return store.withKeyLock(storageKey, () -> {
            var cached = store.get(storageKey);
            if (cached.isPresent()) {
                StoredUserCreateOutcome o = cached.get();
                if (!o.fingerprintSha256().equals(fingerprint)) {
                    throw new IdempotencyPayloadConflictException();
                }
                return ResponseEntity.status(o.httpStatus())
                        .body(objectMapper.readValue(o.responseBodyJson(), Object.class));
            }

            ResponseEntity<?> response = executeCreate(request);
            String bodyJson = objectMapper.writeValueAsString(response.getBody());
            store.putWithMerge(storageKey,
                    new StoredUserCreateOutcome(fingerprint, response.getStatusCode().value(), bodyJson),
                    ttlSeconds);
            return response;
        });
    }

    private ResponseEntity<?> executeCreate(CreateUserRequest request) {
        try {
            User entity = userMapper.toEntity(request);
            userService.saveUser(entity);
            return ResponseEntity.status(HttpStatus.CREATED).body(new MessageResponse("added"));
        } catch (DuplicateEmailException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(
                    new ApiErrorResponse(ex.getMessage(), HttpStatus.CONFLICT.value(), java.time.Instant.now()));
        }
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
