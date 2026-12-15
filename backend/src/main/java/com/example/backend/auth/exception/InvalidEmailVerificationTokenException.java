package com.example.backend.auth.exception;

public class InvalidEmailVerificationTokenException extends RuntimeException {

    public InvalidEmailVerificationTokenException() {
        super("This verification link is invalid or has expired");
    }
}
