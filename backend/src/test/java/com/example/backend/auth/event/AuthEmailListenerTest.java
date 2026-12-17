package com.example.backend.auth.event;

import com.example.backend.config.EmailChangeProperties;
import com.example.backend.config.EmailVerificationProperties;
import com.example.backend.config.PasswordResetProperties;
import com.example.backend.notification.client.NovuClient;
import com.example.backend.notification.dto.NovuSubscriber;
import com.example.backend.notification.exception.NovuTriggerException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.ResourceAccessException;

import java.time.Duration;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AuthEmailListenerTest {

    private static final NovuSubscriber JANE = new NovuSubscriber("1", "jane@example.com", "Jane", "Doe");

    @Mock
    private NovuClient novuClient;

    private AuthEmailListener authEmailListener;

    @BeforeEach
    void setUp() {
        authEmailListener = new AuthEmailListener(novuClient,
                new PasswordResetProperties(Duration.ofMinutes(30), "https://example.com/reset-password"),
                new EmailVerificationProperties(Duration.ofHours(24), "https://example.com/verify-email"),
                new EmailChangeProperties(Duration.ofHours(1), "https://example.com/confirm-email",
                        Duration.ofDays(7), "https://example.com/undo-email-change"));
    }

    @Test
    void sendsResetEmail() {
        authEmailListener.sendResetEmail(
                new PasswordResetRequested(1L, "jane@example.com", "Jane", "Doe", "raw"));

        verify(novuClient).trigger("PASSWORD_RESET", JANE, Map.of(
                "firstName", "Jane",
                "resetUrl", "https://example.com/reset-password?token=raw",
                "expiresInMinutes", "30"));
    }

    @Test
    void sendsUpdatedEmail() {
        authEmailListener.sendUpdatedEmail(new PasswordUpdated(1L, "jane@example.com", "Jane", "Doe"));

        verify(novuClient).trigger("UPDATED_PASSWORD", JANE, Map.of("firstName", "Jane"));
    }

    @Test
    void sendsVerificationEmail() {
        authEmailListener.sendVerificationEmail(
                new EmailVerificationRequested(1L, "jane@example.com", "Jane", "Doe", "raw"));

        verify(novuClient).trigger("EMAIL_VERIFICATION", JANE, Map.of(
                "firstName", "Jane",
                "verifyUrl", "https://example.com/verify-email?token=raw",
                "expiresInHours", "24"));
    }

    @Test
    void sendsEmailChangeConfirmationToNewAddress() {
        authEmailListener.sendEmailChangeConfirmation(
                new EmailChangeRequested(1L, "jane@example.com", "new@example.com", "Jane", "Doe", "raw", "undo"));

        verify(novuClient).trigger("EMAIL_CHANGE_CONFIRMATION",
                new NovuSubscriber("1-new-email", "new@example.com", "Jane", "Doe"), Map.of(
                        "firstName", "Jane",
                        "confirmUrl", "https://example.com/confirm-email?token=raw",
                        "expiresInMinutes", "60"));
    }

    @Test
    void sendsEmailChangeWarningToCurrentAddress() {
        authEmailListener.sendEmailChangeWarning(
                new EmailChangeRequested(1L, "jane@example.com", "new@example.com", "Jane", "Doe", "raw", "undo"));

        verify(novuClient).trigger("EMAIL_CHANGE_REQUESTED", JANE, Map.of(
                "firstName", "Jane",
                "undoUrl", "https://example.com/undo-email-change?token=undo",
                "expiresInDays", "7"));
    }

    @ParameterizedTest
    @MethodSource("novuFailures")
    void doesNotThrowWhenNovuFails(RuntimeException failure) {
        doThrow(failure).when(novuClient).trigger(any(), any(), any());

        assertThatCode(() -> authEmailListener.sendUpdatedEmail(
                new PasswordUpdated(1L, "jane@example.com", "Jane", "Doe"))).doesNotThrowAnyException();
    }

    private static Stream<RuntimeException> novuFailures() {
        return Stream.of(
                new NovuTriggerException("UPDATED_PASSWORD", "trigger_not_active"),
                new ResourceAccessException("Connection refused"));
    }
}
