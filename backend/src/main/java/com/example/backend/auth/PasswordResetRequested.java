package com.example.backend.auth;

public record PasswordResetRequested(
        Long userId,
        String email,
        String firstName,
        String lastName,
        String rawToken
) {
}
