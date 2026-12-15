package com.example.backend.notification.dto;

public record NovuSubscriber(
        String subscriberId,
        String email,
        String firstName,
        String lastName
) {
}
