package com.example.backend.auth.exception;

import lombok.Getter;

import java.time.Duration;

@Getter
public class EmailLimitReachedException extends RuntimeException {

    private final long retryAfterSeconds;

    public EmailLimitReachedException(Duration retryAfter) {
        super("An email was sent recently");
        this.retryAfterSeconds = Math.max(1, retryAfter.toSeconds());
    }
}
