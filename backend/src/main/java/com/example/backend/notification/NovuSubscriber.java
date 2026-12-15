package com.example.backend.notification;

public record NovuSubscriber(
        String subscriberId,
        String email,
        String firstName,
        String lastName
) {
}
