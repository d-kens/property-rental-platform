package com.example.backend.auth.dto;

import com.example.backend.user.Role;
import com.example.backend.user.User;
import com.example.backend.user.UserStatus;

import java.time.LocalDateTime;
import java.util.Set;

public record UserResponse(
        Long id,
        String email,
        String firstName,
        String lastName,
        String phoneNumber,
        Set<Role> roles,
        UserStatus status,
        boolean emailVerified,
        LocalDateTime createdAt
) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.getPhoneNumber(),
                Set.copyOf(user.getRoles()),
                user.getStatus(),
                user.isEmailVerified(),
                user.getCreatedAt()
        );
    }
}
