package com.example.backend.notification;

public class NovuTriggerException extends RuntimeException {

    public NovuTriggerException(String workflowId, String status) {
        super("Novu did not process workflow %s, status: %s".formatted(workflowId, status));
    }
}
