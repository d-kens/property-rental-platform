package com.example.backend.auth.exception;

public class InvalidEmailChangeTokenException extends RuntimeException {

    public InvalidEmailChangeTokenException() {
        super("This confirmation link is invalid or has expired");
    }
}
