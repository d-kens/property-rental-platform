package com.example.backend.auth.exception;

public class AccountNotFoundException extends RuntimeException {

    public AccountNotFoundException() {
        super("Account no longer exists");
    }
}
