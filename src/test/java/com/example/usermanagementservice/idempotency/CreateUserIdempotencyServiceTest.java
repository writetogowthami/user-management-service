package com.example.usermanagementservice.idempotency;

import com.example.usermanagementservice.dto.user.CreateUserRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
class CreateUserIdempotencyServiceTest {

    @Autowired
    private CreateUserIdempotencyService createUserIdempotencyService;

    @Test
    void sameKeyDifferentPayloadThrowsConflict() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String key = "svc-key-" + suffix;
        CreateUserRequest a = new CreateUserRequest("Aa", "One", "svc-a-" + suffix + "@example.com", "password123");
        CreateUserRequest b = new CreateUserRequest("Bb", "Two", "svc-b-" + suffix + "@example.com", "password123");

        ResponseEntity<?> first = createUserIdempotencyService.createUser(key, a);
        assertEquals(201, first.getStatusCode().value());

        assertThrows(com.example.usermanagementservice.exception.IdempotencyPayloadConflictException.class,
                () -> createUserIdempotencyService.createUser(key, b));
    }
}
