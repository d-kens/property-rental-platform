package com.example.backend.auth.event;

import com.example.backend.config.EmailChangeProperties;
import com.example.backend.config.EmailVerificationProperties;
import com.example.backend.config.PasswordResetProperties;
import com.example.backend.notification.client.NovuClient;
import com.example.backend.notification.dto.NovuSubscriber;
import com.example.backend.notification.exception.NovuTriggerException;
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
public class AuthEmailListener {

    private static final String PASSWORD_RESET = "PASSWORD_RESET";
    private static final String PASSWORD_UPDATED = "PASSWORD_UPDATED";
    private static final String EMAIL_VERIFICATION = "EMAIL_VERIFICATION";
    private static final String EMAIL_CHANGE_CONFIRMATION = "EMAIL_CHANGE_CONFIRMATION";
    private static final String EMAIL_CHANGE_REQUESTED = "EMAIL_CHANGE_REQUESTED";

    private final NovuClient novuClient;
    private final PasswordResetProperties passwordResetProperties;
    private final EmailVerificationProperties emailVerificationProperties;
    private final EmailChangeProperties emailChangeProperties;

    @Async
    @TransactionalEventListener
    public void sendResetEmail(PasswordResetRequested event) {
        String resetUrl = UriComponentsBuilder.fromUriString(passwordResetProperties.url())
                .queryParam("token", event.rawToken())
                .toUriString();
        NovuSubscriber subscriber = new NovuSubscriber(
                event.userId().toString(), event.email(), event.firstName(), event.lastName());
        Map<String, String> payload = Map.of(
                "firstName", event.firstName(),
                "resetUrl", resetUrl,
                "expiresInMinutes", String.valueOf(passwordResetProperties.tokenTtl().toMinutes()));

        send(PASSWORD_RESET, subscriber, payload);
    }

    @Async
    @TransactionalEventListener
    public void sendUpdatedEmail(PasswordUpdated event) {
        NovuSubscriber subscriber = new NovuSubscriber(
                event.userId().toString(), event.email(), event.firstName(), event.lastName());

        send(PASSWORD_UPDATED, subscriber, Map.of("firstName", event.firstName()));
    }

    @Async
    @TransactionalEventListener
    public void sendVerificationEmail(EmailVerificationRequested event) {
        String verifyUrl = UriComponentsBuilder.fromUriString(emailVerificationProperties.url())
                .queryParam("token", event.rawToken())
                .toUriString();
        NovuSubscriber subscriber = new NovuSubscriber(
                event.userId().toString(), event.email(), event.firstName(), event.lastName());
        Map<String, String> payload = Map.of(
                "firstName", event.firstName(),
                "verifyUrl", verifyUrl,
                "expiresInHours", String.valueOf(emailVerificationProperties.tokenTtl().toHours()));

        send(EMAIL_VERIFICATION, subscriber, payload);
    }

    @Async
    @TransactionalEventListener
    public void sendEmailChangeConfirmation(EmailChangeRequested event) {
        String confirmUrl = UriComponentsBuilder.fromUriString(emailChangeProperties.url())
                .queryParam("token", event.rawToken())
                .toUriString();
        NovuSubscriber subscriber = new NovuSubscriber(
                event.userId() + "-new-email", event.newEmail(), event.firstName(), event.lastName());
        Map<String, String> payload = Map.of(
                "firstName", event.firstName(),
                "confirmUrl", confirmUrl,
                "expiresInMinutes", String.valueOf(emailChangeProperties.tokenTtl().toMinutes()));

        send(EMAIL_CHANGE_CONFIRMATION, subscriber, payload);
    }

    @Async
    @TransactionalEventListener
    public void sendEmailChangeWarning(EmailChangeRequested event) {
        NovuSubscriber subscriber = new NovuSubscriber(
                event.userId().toString(), event.currentEmail(), event.firstName(), event.lastName());

        String undoUrl = UriComponentsBuilder.fromUriString(emailChangeProperties.undoUrl())
                .queryParam("token", event.rawUndoToken())
                .toUriString();
        Map<String, String> payload = Map.of(
                "firstName", event.firstName(),
                "undoUrl", undoUrl,
                "expiresInDays", String.valueOf(emailChangeProperties.undoTokenTtl().toDays()));

        send(EMAIL_CHANGE_REQUESTED, subscriber, payload);
    }

    private void send(String workflowId, NovuSubscriber subscriber, Map<String, String> payload) {
        try {
            novuClient.trigger(workflowId, subscriber, payload);
        } catch (RestClientException | NovuTriggerException e) {
            log.error("Failed to send {} email to user {}", workflowId, subscriber.subscriberId(), e);
        }
    }
}
