package com.example.backend.auth.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class RefreshTokenCookiesTest {

    @Test
    void addsSecureFlagWhenEnabled() {
        RefreshTokenCookies cookies = new RefreshTokenCookies(Duration.ofDays(7), true);

        ResponseCookie created = cookies.create("token");
        ResponseCookie cleared = cookies.clear();

        assertThat(created.isSecure()).isTrue();
        assertThat(created.toString()).contains("Secure");
        assertThat(cleared.isSecure()).isTrue();
        assertThat(cleared.toString()).contains("Secure");
    }
}
