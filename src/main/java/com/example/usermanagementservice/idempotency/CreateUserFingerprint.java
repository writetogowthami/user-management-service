package com.example.usermanagementservice.idempotency;

import com.example.usermanagementservice.dto.user.CreateUserRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

public final class CreateUserFingerprint {

    private CreateUserFingerprint() {
    }

    public static String sha256Hex(CreateUserRequest request) {
        String canonical = normalizeEmail(request.email())
                + "|" + request.firstName().trim()
                + "|" + request.lastName().trim()
                + "|" + request.password();
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
