package com.example.backend.auth.event;

public record PasswordUpdated(
        Long userId,
        String email,
        String firstName,
        String lastName
) {
}
