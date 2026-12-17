package com.example.backend.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record UndoEmailChangeRequest(
        @NotBlank String token
) {
}
