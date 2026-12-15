package com.example.backend.auth;

import com.example.backend.config.PasswordResetProperties;
import com.example.backend.notification.NovuClient;
import com.example.backend.notification.NovuSubscriber;
import com.example.backend.notification.NovuTriggerException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class PasswordResetEmailListener {

    private static final String PASSWORD_RESET = "PASSWORD_RESET";
    private static final String PASSWORD_UPDATED = "PASSWORD_UPDATED";

    private final NovuClient novuClient;
    private final PasswordResetProperties properties;

    @Async
    @TransactionalEventListener
    public void sendResetEmail(PasswordResetRequested event) {
        String resetUrl = UriComponentsBuilder.fromUriString(properties.url())
                .queryParam("token", event.rawToken())
                .toUriString();
        NovuSubscriber subscriber = new NovuSubscriber(
                event.userId().toString(), event.email(), event.firstName(), event.lastName());
        Map<String, Object> payload = Map.of(
                "firstName", event.firstName(),
                "resetUrl", resetUrl,
                "expiresInMinutes", properties.tokenTtl().toMinutes());

        send(PASSWORD_RESET, subscriber, payload);
    }

    @Async
    @TransactionalEventListener
    public void sendUpdatedEmail(PasswordUpdated event) {
        NovuSubscriber subscriber = new NovuSubscriber(
                event.userId().toString(), event.email(), event.firstName(), event.lastName());

        send(PASSWORD_UPDATED, subscriber, Map.of("firstName", event.firstName()));
    }

    private void send(String workflowId, NovuSubscriber subscriber, Map<String, Object> payload) {
        try {
            novuClient.trigger(workflowId, subscriber, payload);
        } catch (RestClientException | NovuTriggerException e) {
            log.error("Failed to send {} email to user {}", workflowId, subscriber.subscriberId(), e);
        }
    }
}
