package com.example.backend.user.exception;

public class OwnAdminAccountException extends RuntimeException {

    public OwnAdminAccountException() {
        super("Admins cannot delete or suspend their own account, or remove their own admin role");
    }
}
