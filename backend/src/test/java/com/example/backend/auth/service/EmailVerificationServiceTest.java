package com.example.backend.auth.service;

import com.example.backend.auth.entity.EmailVerificationToken;
import com.example.backend.auth.event.EmailVerificationRequested;
import com.example.backend.auth.exception.AccountNotFoundException;
import com.example.backend.auth.exception.EmailLimitReachedException;
import com.example.backend.auth.exception.InvalidEmailVerificationTokenException;
import com.example.backend.auth.repository.EmailVerificationTokenRepository;
import com.example.backend.config.EmailLimitProperties;
import com.example.backend.config.EmailVerificationProperties;
import com.example.backend.user.entity.User;
import com.example.backend.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailVerificationServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private EmailVerificationTokenRepository emailVerificationTokenRepository;

    @Mock
    private TokenService tokenService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private EmailVerificationService emailVerificationService;

    @BeforeEach
    void setUp() {
        EmailVerificationProperties properties = new EmailVerificationProperties(
                Duration.ofHours(24), "http://localhost:4200/verify-email");
        emailVerificationService = new EmailVerificationService(
                userRepository, emailVerificationTokenRepository, tokenService, properties, eventPublisher,
                new EmailLimiter(new EmailLimitProperties(Duration.ofMinutes(1), 5)));
    }

    @Test
    void sendLinkStoresHashAndPublishesRawToken() {
        User user = jane(false);
        when(tokenService.generateOpaqueToken()).thenReturn("raw");
        when(tokenService.hashToken("raw")).thenReturn("hash");

        emailVerificationService.sendLink(user);

        ArgumentCaptor<EmailVerificationToken> captor = ArgumentCaptor.forClass(EmailVerificationToken.class);
        verify(emailVerificationTokenRepository).save(captor.capture());
        EmailVerificationToken saved = captor.getValue();
        assertThat(saved.getUser()).isSameAs(user);
        assertThat(saved.getTokenHash()).isEqualTo("hash");
        assertThat(saved.getExpiresAt())
                .isCloseTo(LocalDateTime.now().plusHours(24), within(Duration.ofSeconds(5)));
        verify(eventPublisher).publishEvent(
                new EmailVerificationRequested(1L, "jane@example.com", "Jane", "Doe", "raw"));
    }

    @Test
    void resendLinkSendsToUnverifiedUser() {
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(jane(false)));
        when(tokenService.generateOpaqueToken()).thenReturn("raw");
        when(tokenService.hashToken("raw")).thenReturn("hash");

        Duration wait = emailVerificationService.resendLink(1L);

        assertThat(wait).isEqualTo(Duration.ofMinutes(1));
        verify(eventPublisher).publishEvent(
                new EmailVerificationRequested(1L, "jane@example.com", "Jane", "Doe", "raw"));
    }

    @Test
    void resendLinkDoesNothingForVerifiedUser() {
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(jane(true)));

        emailVerificationService.resendLink(1L);

        verifyNoInteractions(emailVerificationTokenRepository, tokenService, eventPublisher);
    }

    @Test
    void resendLinkTooSoonSaysHowLongToWait() {
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(jane(false)));
        when(emailVerificationTokenRepository.findSentTimes(eq(1L), any()))
                .thenReturn(List.of(LocalDateTime.now().minusSeconds(20)));

        assertThatThrownBy(() -> emailVerificationService.resendLink(1L))
                .isInstanceOfSatisfying(EmailLimitReachedException.class,
                        e -> assertThat(e.getRetryAfterSeconds()).isBetween(35L, 40L));
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void resendLinkRejectsDeletedAccount() {
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> emailVerificationService.resendLink(1L))
                .isInstanceOf(AccountNotFoundException.class);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void verifyMarksEmailVerified() {
        User user = jane(false);
        givenStoredToken(user, LocalDateTime.now().plusHours(1));

        emailVerificationService.verify("raw");

        assertThat(user.isEmailVerified()).isTrue();
    }

    @Test
    void verifyAcceptsExpiredLinkWhenAlreadyVerified() {
        User user = jane(true);
        givenStoredToken(user, LocalDateTime.now().minusDays(1));

        assertThatCode(() -> emailVerificationService.verify("raw")).doesNotThrowAnyException();
        assertThat(user.isEmailVerified()).isTrue();
    }

    @Test
    void verifyRejectsExpiredLink() {
        User user = jane(false);
        givenStoredToken(user, LocalDateTime.now().minusSeconds(1));

        assertThatThrownBy(() -> emailVerificationService.verify("raw"))
                .isInstanceOf(InvalidEmailVerificationTokenException.class);
        assertThat(user.isEmailVerified()).isFalse();
    }

    @Test
    void verifyRejectsUnknownLink() {
        when(tokenService.hashToken("raw")).thenReturn("hash");
        when(emailVerificationTokenRepository.findByTokenHash("hash")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> emailVerificationService.verify("raw"))
                .isInstanceOf(InvalidEmailVerificationTokenException.class);
    }

    private void givenStoredToken(User user, LocalDateTime expiresAt) {
        EmailVerificationToken token = new EmailVerificationToken();
        token.setUser(user);
        token.setTokenHash("hash");
        token.setExpiresAt(expiresAt);
        when(tokenService.hashToken("raw")).thenReturn("hash");
        when(emailVerificationTokenRepository.findByTokenHash("hash")).thenReturn(Optional.of(token));
    }

    private User jane(boolean emailVerified) {
        User user = new User();
        user.setId(1L);
        user.setEmail("jane@example.com");
        user.setFirstName("Jane");
        user.setLastName("Doe");
        user.setEmailVerified(emailVerified);
        return user;
    }
}
