package com.example.backend.auth.service;

import com.example.backend.config.EmailLimitProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
public class EmailLimiter {

    private static final Duration HOUR = Duration.ofHours(1);

    private final EmailLimitProperties properties;

    public LocalDateTime countedSince(LocalDateTime now) {
        return now.minus(HOUR);
    }

    public Duration waitAfterSending() {
        return properties.interval();
    }

    public Duration timeUntilAllowed(List<LocalDateTime> sentNewestFirst, LocalDateTime now) {
        if (sentNewestFirst.isEmpty()) {
            return Duration.ZERO;
        }

        LocalDateTime allowedAt = sentNewestFirst.getFirst().plus(properties.interval());
        if (sentNewestFirst.size() >= properties.maxPerHour()) {
            LocalDateTime hourlyLimitEndsAt = sentNewestFirst.get(properties.maxPerHour() - 1).plus(HOUR);
            if (hourlyLimitEndsAt.isAfter(allowedAt)) {
                allowedAt = hourlyLimitEndsAt;
            }
        }
        return allowedAt.isAfter(now) ? Duration.between(now, allowedAt) : Duration.ZERO;
    }
}
