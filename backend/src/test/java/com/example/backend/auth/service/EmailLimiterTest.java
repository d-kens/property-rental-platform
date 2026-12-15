package com.example.backend.auth.service;

import com.example.backend.config.EmailLimitProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class EmailLimiterTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 15, 18, 0);

    private final EmailLimiter emailLimiter = new EmailLimiter(new EmailLimitProperties(Duration.ofMinutes(1), 5));

    @Test
    void allowsFirstEmail() {
        assertThat(timeUntilAllowed()).isZero();
    }

    @Test
    void waitsForTheRestOfTheMinute() {
        assertThat(timeUntilAllowed(20)).isEqualTo(Duration.ofSeconds(40));
    }

    @Test
    void allowsAnotherAfterAMinute() {
        assertThat(timeUntilAllowed(60)).isZero();
    }

    @Test
    void allowsFifthEmailInTheHour() {
        assertThat(timeUntilAllowed(120, 240, 360, 480)).isZero();
    }

    @Test
    void waitsUntilOldestOfFiveIsAnHourOld() {
        assertThat(timeUntilAllowed(120, 240, 360, 480, 3000)).isEqualTo(Duration.ofMinutes(10));
    }

    @Test
    void usesTheLongerOfBothWaits() {
        assertThat(timeUntilAllowed(10, 240, 360, 480, 3590)).isEqualTo(Duration.ofSeconds(50));
    }

    private Duration timeUntilAllowed(int... secondsAgoNewestFirst) {
        List<LocalDateTime> sent = IntStream.of(secondsAgoNewestFirst).mapToObj(NOW::minusSeconds).toList();
        return emailLimiter.timeUntilAllowed(sent, NOW);
    }
}
