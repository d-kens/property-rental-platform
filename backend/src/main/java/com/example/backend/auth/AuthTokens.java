package com.example.backend.auth;

import com.example.backend.auth.dto.LoginResponse;

public record AuthTokens(
        LoginResponse response,
        String refreshToken
) {
}
