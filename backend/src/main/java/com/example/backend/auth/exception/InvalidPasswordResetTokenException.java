package com.example.backend.auth.exception;

public class InvalidPasswordResetTokenException extends RuntimeException {

    public InvalidPasswordResetTokenException() {
        super("This reset link is invalid or has expired");
    }
}
