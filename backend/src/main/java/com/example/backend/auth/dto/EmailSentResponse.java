package com.example.backend.auth.dto;

public record EmailSentResponse(
        long retryAfterSeconds
) {
}
