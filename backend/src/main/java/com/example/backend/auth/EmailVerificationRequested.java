package com.example.backend.auth;

public record EmailVerificationRequested(
        Long userId,
        String email,
        String firstName,
        String lastName,
        String rawToken
) {
}
