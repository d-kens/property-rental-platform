package com.example.backend.auth.service;

import com.example.backend.auth.entity.PasswordResetToken;
import com.example.backend.auth.event.PasswordResetRequested;
import com.example.backend.auth.event.PasswordUpdated;
import com.example.backend.auth.exception.InvalidPasswordResetTokenException;
import com.example.backend.auth.repository.EmailChangeTokenRepository;
import com.example.backend.auth.repository.PasswordResetTokenRepository;
import com.example.backend.auth.repository.RefreshTokenRepository;
import com.example.backend.config.EmailLimitProperties;
import com.example.backend.config.PasswordResetProperties;
import com.example.backend.user.entity.User;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private EmailChangeTokenRepository emailChangeTokenRepository;

    @Mock
    private TokenService tokenService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private PasswordResetService passwordResetService;

    @BeforeEach
    void setUp() {
        PasswordResetProperties properties = new PasswordResetProperties(
                Duration.ofMinutes(30), "http://localhost:4200/reset-password");
        passwordResetService = new PasswordResetService(userRepository, passwordResetTokenRepository,
                refreshTokenRepository, emailChangeTokenRepository, tokenService, passwordEncoder, properties, eventPublisher,
                new EmailLimiter(new EmailLimitProperties(Duration.ofMinutes(1), 5)));
    }

    @Test
    void requestResetCancelsEarlierLinksThenStoresHashAndPublishesRawToken() {
        User user = jane();
        when(userRepository.findByEmailForUpdate("jane@example.com")).thenReturn(Optional.of(user));
        when(tokenService.generateOpaqueToken()).thenReturn("raw");
        when(tokenService.hashToken("raw")).thenReturn("hash");

        Duration wait = passwordResetService.requestReset("jane@example.com");

        assertThat(wait).isEqualTo(Duration.ofMinutes(1));
        ArgumentCaptor<PasswordResetToken> captor = ArgumentCaptor.forClass(PasswordResetToken.class);
        InOrder inOrder = inOrder(passwordResetTokenRepository);
        inOrder.verify(passwordResetTokenRepository).markAllUsedByUserId(eq(1L), any());
        inOrder.verify(passwordResetTokenRepository).save(captor.capture());
        PasswordResetToken saved = captor.getValue();
        assertThat(saved.getUser()).isSameAs(user);
        assertThat(saved.getTokenHash()).isEqualTo("hash");
        assertThat(saved.getUsedAt()).isNull();
        assertThat(saved.getExpiresAt())
                .isCloseTo(LocalDateTime.now().plusMinutes(30), within(Duration.ofSeconds(5)));
        verify(eventPublisher).publishEvent(
                new PasswordResetRequested(1L, "jane@example.com", "Jane", "Doe", "raw"));
    }

    @Test
    void requestResetIgnoresUnknownEmail() {
        when(userRepository.findByEmailForUpdate("nobody@example.com")).thenReturn(Optional.empty());

        Duration wait = passwordResetService.requestReset("nobody@example.com");

        assertThat(wait).isEqualTo(Duration.ofMinutes(1));

        verifyNoInteractions(passwordResetTokenRepository, tokenService, eventPublisher);
    }

    @Test
    void requestResetTooSoonKeepsEarlierLinkAndGivesSameAnswer() {
        when(userRepository.findByEmailForUpdate("jane@example.com")).thenReturn(Optional.of(jane()));
        when(passwordResetTokenRepository.findSentTimes(eq(1L), any()))
                .thenReturn(List.of(LocalDateTime.now().minusSeconds(20)));

        Duration wait = passwordResetService.requestReset("jane@example.com");

        assertThat(wait).isEqualTo(Duration.ofMinutes(1));
        verify(passwordResetTokenRepository, never()).markAllUsedByUserId(any(), any());
        verify(passwordResetTokenRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void resetPasswordChangesPasswordRevokesSessionsAndPublishesUpdate() {
        User user = jane();
        when(tokenService.hashToken("raw")).thenReturn("hash");
        when(passwordResetTokenRepository.findByTokenHash("hash"))
                .thenReturn(Optional.of(storedToken(user, LocalDateTime.now().plusMinutes(5))));
        when(passwordResetTokenRepository.markUsedIfUnused(eq(10L), any())).thenReturn(1);
        when(passwordEncoder.encode("new-password")).thenReturn("new-hash");

        passwordResetService.resetPassword("raw", "new-password");

        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        verify(refreshTokenRepository).revokeAllByUserId(eq(1L), any());
        verify(emailChangeTokenRepository).markAllUsedByUserId(eq(1L), any());
        verify(eventPublisher).publishEvent(new PasswordUpdated(1L, "jane@example.com", "Jane", "Doe"));
    }

    @Test
    void resetPasswordRejectsUnknownToken() {
        when(tokenService.hashToken("raw")).thenReturn("hash");
        when(passwordResetTokenRepository.findByTokenHash("hash")).thenReturn(Optional.empty());

        assertResetRejected();
    }

    @Test
    void resetPasswordRejectsExpiredTokenWithoutUsingIt() {
        when(tokenService.hashToken("raw")).thenReturn("hash");
        when(passwordResetTokenRepository.findByTokenHash("hash"))
                .thenReturn(Optional.of(storedToken(jane(), LocalDateTime.now().minusSeconds(1))));

        assertResetRejected();
        verify(passwordResetTokenRepository, never()).markUsedIfUnused(anyLong(), any());
    }

    @Test
    void resetPasswordRejectsTokenUsedByAnotherRequest() {
        when(tokenService.hashToken("raw")).thenReturn("hash");
        when(passwordResetTokenRepository.findByTokenHash("hash"))
                .thenReturn(Optional.of(storedToken(jane(), LocalDateTime.now().plusMinutes(5))));
        when(passwordResetTokenRepository.markUsedIfUnused(eq(10L), any())).thenReturn(0);

        assertResetRejected();
    }

    private void assertResetRejected() {
        assertThatThrownBy(() -> passwordResetService.resetPassword("raw", "new-password"))
                .isInstanceOf(InvalidPasswordResetTokenException.class);
        verifyNoInteractions(passwordEncoder, refreshTokenRepository, eventPublisher);
    }

    private PasswordResetToken storedToken(User user, LocalDateTime expiresAt) {
        PasswordResetToken token = new PasswordResetToken();
        token.setId(10L);
        token.setUser(user);
        token.setTokenHash("hash");
        token.setExpiresAt(expiresAt);
        return token;
    }

    private User jane() {
        User user = new User();
        user.setId(1L);
        user.setEmail("jane@example.com");
        user.setPasswordHash("old-hash");
        user.setFirstName("Jane");
        user.setLastName("Doe");
        return user;
    }
}
