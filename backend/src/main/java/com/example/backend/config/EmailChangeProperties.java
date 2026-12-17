package com.example.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.email-change")
public record EmailChangeProperties(
        Duration tokenTtl,
        String url,
        Duration undoTokenTtl,
        String undoUrl
) {
}
