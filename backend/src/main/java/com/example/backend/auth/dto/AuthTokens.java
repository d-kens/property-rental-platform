package com.example.backend.auth.dto;


public record AuthTokens(
        LoginResponse response,
        String refreshToken
) {
}
