package com.example.backend.auth.dto;

import com.example.backend.common.validators.ValidPhoneNumber;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @ValidPhoneNumber String phoneNumber
) {
}
