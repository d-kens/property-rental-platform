package com.example.backend.auth.event;

public record EmailChangeRequested(
        Long userId,
        String currentEmail,
        String newEmail,
        String firstName,
        String lastName,
        String rawToken,
        String rawUndoToken
) {
}
