package com.example.backend.auth.exception;

public class PhoneNumberAlreadyRegisteredException extends RuntimeException {

    public PhoneNumberAlreadyRegisteredException() {
        super("Phone number is already registered");
    }
}
