package com.example.usermanagementservice.idempotency;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class UserCreateIdempotencyStoreTest {

    @Autowired
    private UserCreateIdempotencyStore store;

    @Test
    void putThenGetReturnsOutcome() {
        String key = "test-storage-key-1";
        store.putWithMerge(key, new StoredUserCreateOutcome("fp1", 201, "{\"message\":\"added\"}"), 3600);
        assertTrue(store.get(key).isPresent());
        assertEquals(201, store.get(key).get().httpStatus());
    }
}
