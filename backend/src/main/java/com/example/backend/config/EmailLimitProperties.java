package com.example.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.email-limit")
public record EmailLimitProperties(
        Duration interval,
        int maxPerHour
) {
}
