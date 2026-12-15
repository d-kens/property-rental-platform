package com.example.backend.auth;

public record PasswordUpdated(
        Long userId,
        String email,
        String firstName,
        String lastName
) {
}
