package com.example.backend.user.dto;

import com.example.backend.common.validators.ValidPhoneNumber;
import com.example.backend.user.entity.Role;
import com.example.backend.user.entity.UserStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;

public record UpdateUserRequest(
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @ValidPhoneNumber String phoneNumber,
        @NotEmpty Set<@NotNull Role> roles,
        @NotNull UserStatus status
) {
}
