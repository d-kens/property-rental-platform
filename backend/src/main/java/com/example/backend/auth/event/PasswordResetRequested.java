package com.example.backend.auth.event;

public record PasswordResetRequested(
        Long userId,
        String email,
        String firstName,
        String lastName,
        String rawToken
) {
}
