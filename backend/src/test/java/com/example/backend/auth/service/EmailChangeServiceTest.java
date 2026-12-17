package com.example.backend.auth.service;

import com.example.backend.auth.dto.ChangeEmailRequest;
import com.example.backend.auth.entity.EmailChangeToken;
import com.example.backend.auth.event.EmailChangeRequested;
import com.example.backend.auth.exception.AccountSuspendedException;
import com.example.backend.auth.exception.EmailAlreadyRegisteredException;
import com.example.backend.auth.exception.EmailLimitReachedException;
import com.example.backend.auth.exception.IncorrectPasswordException;
import com.example.backend.auth.exception.InvalidEmailChangeTokenException;
import com.example.backend.auth.repository.EmailChangeTokenRepository;
import com.example.backend.auth.repository.PasswordResetTokenRepository;
import com.example.backend.auth.repository.RefreshTokenRepository;
import com.example.backend.config.EmailChangeProperties;
import com.example.backend.config.EmailLimitProperties;
import com.example.backend.user.entity.User;
import com.example.backend.user.entity.UserStatus;
import com.example.backend.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailChangeServiceTest {

    private static final ChangeEmailRequest REQUEST = new ChangeEmailRequest("new@example.com", "secret123");

    @Mock
    private UserRepository userRepository;

    @Mock
    private EmailChangeTokenRepository emailChangeTokenRepository;

    @Mock
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordResetService passwordResetService;

    @Mock
    private TokenService tokenService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private EmailChangeService emailChangeService;

    private final User jane = jane();

    @BeforeEach
    void setUp() {
        emailChangeService = new EmailChangeService(userRepository, emailChangeTokenRepository,
                passwordResetTokenRepository, refreshTokenRepository, passwordResetService, tokenService, passwordEncoder,
                new EmailChangeProperties(Duration.ofHours(1), "http://localhost:4200/confirm-email",
                        Duration.ofDays(7), "http://localhost:4200/undo-email-change"),
                eventPublisher, new EmailLimiter(new EmailLimitProperties(Duration.ofMinutes(1), 5)));
    }

    @Test
    void requestCancelsEarlierLinksAndKeepsCurrentEmail() {
        givenCorrectPassword();
        when(tokenService.generateOpaqueToken()).thenReturn("raw", "undo");
        when(tokenService.hashToken("raw")).thenReturn("hash");
        when(tokenService.hashToken("undo")).thenReturn("undo-hash");

        Duration wait = emailChangeService.requestChange(1L, REQUEST);

        assertThat(wait).isEqualTo(Duration.ofMinutes(1));
        assertThat(jane.getEmail()).isEqualTo("jane@example.com");
        ArgumentCaptor<EmailChangeToken> captor = ArgumentCaptor.forClass(EmailChangeToken.class);
        InOrder order = inOrder(emailChangeTokenRepository);
        order.verify(emailChangeTokenRepository).markAllUsedByUserId(eq(1L), any());
        order.verify(emailChangeTokenRepository).save(captor.capture());
        EmailChangeToken saved = captor.getValue();
        assertThat(saved.getUser()).isSameAs(jane);
        assertThat(saved.getNewEmail()).isEqualTo("new@example.com");
        assertThat(saved.getTokenHash()).isEqualTo("hash");
        assertThat(saved.getOldEmail()).isEqualTo("jane@example.com");
        assertThat(saved.getUndoTokenHash()).isEqualTo("undo-hash");
        assertThat(saved.getUndoExpiresAt())
                .isCloseTo(LocalDateTime.now().plusDays(7), within(Duration.ofSeconds(5)));
        assertThat(saved.getExpiresAt())
                .isCloseTo(LocalDateTime.now().plusHours(1), within(Duration.ofSeconds(5)));
        verify(eventPublisher).publishEvent(
                new EmailChangeRequested(1L, "jane@example.com", "new@example.com", "Jane", "Doe", "raw", "undo"));
    }

    @Test
    void requestRejectsWrongPassword() {
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(jane));
        when(passwordEncoder.matches("secret123", "hashed")).thenReturn(false);

        assertThatThrownBy(() -> emailChangeService.requestChange(1L, REQUEST))
                .isInstanceOf(IncorrectPasswordException.class);
        verifyNoInteractions(emailChangeTokenRepository, eventPublisher);
    }

    @Test
    void requestRejectsSuspendedUser() {
        jane.setStatus(UserStatus.SUSPENDED);
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(jane));

        assertThatThrownBy(() -> emailChangeService.requestChange(1L, REQUEST))
                .isInstanceOf(AccountSuspendedException.class);
        verifyNoInteractions(emailChangeTokenRepository, eventPublisher);
    }

    @Test
    void requestRejectsTakenEmail() {
        givenCorrectPassword();
        when(userRepository.existsByEmail("new@example.com")).thenReturn(true);

        assertThatThrownBy(() -> emailChangeService.requestChange(1L, REQUEST))
                .isInstanceOf(EmailAlreadyRegisteredException.class);
        verifyNoInteractions(emailChangeTokenRepository, eventPublisher);
    }

    @Test
    void requestTooSoonSaysHowLongToWait() {
        givenCorrectPassword();
        when(emailChangeTokenRepository.findSentTimes(eq(1L), any()))
                .thenReturn(List.of(LocalDateTime.now().minusSeconds(20)));

        assertThatThrownBy(() -> emailChangeService.requestChange(1L, REQUEST))
                .isInstanceOf(EmailLimitReachedException.class);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void confirmChangesEmailAndCancelsPasswordResetLinks() {
        givenStoredToken(LocalDateTime.now().plusMinutes(5));
        when(emailChangeTokenRepository.markUsedIfUnused(eq(10L), any())).thenReturn(1);

        emailChangeService.confirmChange("raw");

        assertThat(jane.getEmail()).isEqualTo("new@example.com");
        assertThat(jane.isEmailVerified()).isTrue();
        verify(passwordResetTokenRepository).markAllUsedByUserId(eq(1L), any());
    }

    @Test
    void confirmAgainAfterChangeDoesNothing() {
        jane.setEmail("new@example.com");
        givenStoredToken(LocalDateTime.now().minusMinutes(5));

        emailChangeService.confirmChange("raw");

        verifyNoInteractions(passwordResetTokenRepository, eventPublisher);
    }

    @Test
    void confirmRejectsExpiredLink() {
        givenStoredToken(LocalDateTime.now().minusSeconds(1));

        assertConfirmRejected(InvalidEmailChangeTokenException.class);
    }

    @Test
    void confirmRejectsCancelledLink() {
        givenStoredToken(LocalDateTime.now().plusMinutes(5));
        when(emailChangeTokenRepository.markUsedIfUnused(eq(10L), any())).thenReturn(0);

        assertConfirmRejected(InvalidEmailChangeTokenException.class);
    }

    @Test
    void confirmRejectsSuspendedUser() {
        jane.setStatus(UserStatus.SUSPENDED);
        givenStoredToken(LocalDateTime.now().plusMinutes(5));
        when(emailChangeTokenRepository.markUsedIfUnused(eq(10L), any())).thenReturn(1);

        assertConfirmRejected(AccountSuspendedException.class);
    }

    @Test
    void confirmRejectsEmailTakenInTheMeantime() {
        givenStoredToken(LocalDateTime.now().plusMinutes(5));
        when(emailChangeTokenRepository.markUsedIfUnused(eq(10L), any())).thenReturn(1);
        when(userRepository.existsByEmail("new@example.com")).thenReturn(true);

        assertConfirmRejected(EmailAlreadyRegisteredException.class);
    }

    @Test
    void confirmRejectsUnknownLink() {
        when(tokenService.hashToken("raw")).thenReturn("hash");
        when(emailChangeTokenRepository.findByTokenHash("hash")).thenReturn(Optional.empty());

        assertConfirmRejected(InvalidEmailChangeTokenException.class);
    }

    @Test
    void requestRejectsEmailReservedForAnotherUser() {
        givenCorrectPassword();
        when(emailChangeTokenRepository.isReservedByAnotherUser(eq("new@example.com"), eq(1L), any())).thenReturn(true);

        assertThatThrownBy(() -> emailChangeService.requestChange(1L, REQUEST))
                .isInstanceOf(EmailAlreadyRegisteredException.class);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void undoRestoresEmailSignsOutAndRequiresNewPassword() {
        jane.setEmail("attacker@example.com");
        givenStoredUndoToken(LocalDateTime.now().plusDays(1));
        when(emailChangeTokenRepository.markUndoneIfNotUndone(eq(10L), any())).thenReturn(1);
        when(passwordResetService.createToken(jane)).thenReturn("reset");

        assertThat(emailChangeService.undoChange("undo")).isEqualTo("reset");

        assertThat(jane.getEmail()).isEqualTo("jane@example.com");
        assertThat(jane.isEmailVerified()).isTrue();
        assertThat(jane.getPasswordHash()).isNull();
        verify(emailChangeTokenRepository).markLaterChangesUndone(eq(1L), eq(10L), any());
        verify(emailChangeTokenRepository).markAllUsedByUserId(eq(1L), any());
        verify(refreshTokenRepository).revokeAllByUserId(eq(1L), any());
    }

    @Test
    void undoRejectsExpiredLink() {
        givenStoredUndoToken(LocalDateTime.now().minusSeconds(1));

        assertUndoRejected(InvalidEmailChangeTokenException.class);
    }

    @Test
    void undoRejectsUsedLink() {
        givenStoredUndoToken(LocalDateTime.now().plusDays(1));
        when(emailChangeTokenRepository.markUndoneIfNotUndone(eq(10L), any())).thenReturn(0);

        assertUndoRejected(InvalidEmailChangeTokenException.class);
    }

    @Test
    void undoRejectsSuspendedUser() {
        jane.setStatus(UserStatus.SUSPENDED);
        givenStoredUndoToken(LocalDateTime.now().plusDays(1));
        when(emailChangeTokenRepository.markUndoneIfNotUndone(eq(10L), any())).thenReturn(1);

        assertUndoRejected(AccountSuspendedException.class);
    }

    private void assertUndoRejected(Class<? extends RuntimeException> expected) {
        assertThatThrownBy(() -> emailChangeService.undoChange("undo")).isInstanceOf(expected);
        assertThat(jane.getPasswordHash()).isEqualTo("hashed");
        verifyNoInteractions(refreshTokenRepository, passwordResetService);
    }

    private void givenStoredUndoToken(LocalDateTime undoExpiresAt) {
        EmailChangeToken token = new EmailChangeToken();
        token.setId(10L);
        token.setUser(jane);
        token.setOldEmail("jane@example.com");
        token.setUndoExpiresAt(undoExpiresAt);
        when(tokenService.hashToken("undo")).thenReturn("undo-hash");
        when(emailChangeTokenRepository.findByUndoTokenHash("undo-hash")).thenReturn(Optional.of(token));
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(jane));
    }

    private void assertConfirmRejected(Class<? extends RuntimeException> expected) {
        assertThatThrownBy(() -> emailChangeService.confirmChange("raw")).isInstanceOf(expected);
        assertThat(jane.getEmail()).isEqualTo("jane@example.com");
        verifyNoInteractions(eventPublisher);
    }

    private void givenCorrectPassword() {
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(jane));
        when(passwordEncoder.matches("secret123", "hashed")).thenReturn(true);
    }

    private void givenStoredToken(LocalDateTime expiresAt) {
        EmailChangeToken token = new EmailChangeToken();
        token.setId(10L);
        token.setUser(jane);
        token.setNewEmail("new@example.com");
        token.setTokenHash("hash");
        token.setExpiresAt(expiresAt);
        when(tokenService.hashToken("raw")).thenReturn("hash");
        when(emailChangeTokenRepository.findByTokenHash("hash")).thenReturn(Optional.of(token));
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(jane));
    }

    private static User jane() {
        User user = new User();
        user.setId(1L);
        user.setEmail("jane@example.com");
        user.setPasswordHash("hashed");
        user.setFirstName("Jane");
        user.setLastName("Doe");
        return user;
    }
}
