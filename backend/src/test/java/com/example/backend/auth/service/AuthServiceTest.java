package com.example.backend.auth.service;

import com.example.backend.auth.dto.AuthTokens;
import com.example.backend.auth.dto.ChangePasswordRequest;
import com.example.backend.auth.dto.LoginRequest;
import com.example.backend.auth.dto.LoginResponse;
import com.example.backend.auth.dto.RegisterRequest;
import com.example.backend.auth.dto.UpdateProfileRequest;
import com.example.backend.auth.entity.RefreshToken;
import com.example.backend.auth.event.PasswordUpdated;
import com.example.backend.auth.exception.AccountNotFoundException;
import com.example.backend.auth.exception.AccountSuspendedException;
import com.example.backend.auth.exception.EmailAlreadyRegisteredException;
import com.example.backend.auth.exception.IncorrectPasswordException;
import com.example.backend.auth.exception.InvalidCredentialsException;
import com.example.backend.auth.exception.InvalidRefreshTokenException;
import com.example.backend.auth.exception.PhoneNumberAlreadyRegisteredException;
import com.example.backend.auth.repository.EmailChangeTokenRepository;
import com.example.backend.auth.repository.PasswordResetTokenRepository;
import com.example.backend.auth.repository.RefreshTokenRepository;
import com.example.backend.user.dto.UserResponse;
import com.example.backend.user.entity.Role;
import com.example.backend.user.entity.User;
import com.example.backend.user.entity.UserStatus;
import com.example.backend.user.exception.OwnAdminAccountException;
import com.example.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private TokenService tokenService;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Mock
    private EmailChangeTokenRepository emailChangeTokenRepository;

    @Mock
    private EmailVerificationService emailVerificationService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private AuthService authService;

    @Test
    void registerSavesTenantWithHashedPasswordAndConvertedPhoneNumber() {
        RegisterRequest request = new RegisterRequest(
                "jane@example.com", "secret123", " Jane ", " Doe ", "0712345678");
        when(userRepository.existsByEmail("jane@example.com")).thenReturn(false);
        when(userRepository.existsByPhoneNumber("+254712345678")).thenReturn(false);
        when(passwordEncoder.encode("secret123")).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(1L);
            return saved;
        });

        UserResponse response = authService.register(request);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getPasswordHash()).isEqualTo("hashed");
        assertThat(saved.getFirstName()).isEqualTo("Jane");
        assertThat(saved.getLastName()).isEqualTo("Doe");
        assertThat(saved.getPhoneNumber()).isEqualTo("+254712345678");
        assertThat(saved.getRoles()).containsExactly(Role.TENANT);
        assertThat(saved.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(response.id()).isEqualTo(1L);
        verify(emailVerificationService).sendLink(saved);
        assertThat(response.email()).isEqualTo("jane@example.com");
    }

    @Test
    void registerWithoutPhoneNumberSkipsPhoneCheck() {
        RegisterRequest request = new RegisterRequest(
                "jane@example.com", "secret123", "Jane", "Doe", null);
        when(passwordEncoder.encode("secret123")).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = authService.register(request);

        assertThat(response.phoneNumber()).isNull();
        verify(userRepository, never()).existsByPhoneNumber(any());
    }

    @Test
    void registerSavesBlankPhoneNumberAsNull() {
        RegisterRequest request = new RegisterRequest(
                "jane@example.com", "secret123", "Jane", "Doe", "  ");
        when(passwordEncoder.encode("secret123")).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = authService.register(request);

        assertThat(response.phoneNumber()).isNull();
        verify(userRepository, never()).existsByPhoneNumber(any());
    }

    @Test
    void registerRejectsDuplicateEmail() {
        RegisterRequest request = new RegisterRequest(
                "jane@example.com", "secret123", "Jane", "Doe", null);
        when(userRepository.existsByEmail("jane@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(EmailAlreadyRegisteredException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void registerRejectsEmailReservedForUndoingAChange() {
        RegisterRequest request = new RegisterRequest("old@example.com", "secret123", "John", "Doe", null);
        when(emailChangeTokenRepository.isReserved(eq("old@example.com"), any())).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request)).isInstanceOf(EmailAlreadyRegisteredException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void registerRejectsDuplicatePhoneNumber() {
        RegisterRequest request = new RegisterRequest(
                "jane@example.com", "secret123", "Jane", "Doe", "0712345678");
        when(userRepository.existsByPhoneNumber("+254712345678")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(PhoneNumberAlreadyRegisteredException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void loginReturnsTokenForValidCredentials() {
        User user = activeUser();
        when(userRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret123", "hashed")).thenReturn(true);
        when(tokenService.generateAccessToken(user)).thenReturn("token");
        when(tokenService.accessTokenTtlSeconds()).thenReturn(900L);
        when(tokenService.createRefreshToken(user)).thenReturn("refresh");

        AuthTokens result = authService.login(new LoginRequest("jane@example.com", "secret123"));

        assertThat(result).isEqualTo(new AuthTokens(new LoginResponse("token", "Bearer", 900), "refresh"));
    }

    @Test
    void loginRejectsUnknownEmail() {
        when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertUnauthorized(new LoginRequest("nobody@example.com", "secret123"));
    }

    @Test
    void loginRejectsWrongPassword() {
        when(userRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(activeUser()));
        when(passwordEncoder.matches("wrong", "hashed")).thenReturn(false);

        assertUnauthorized(new LoginRequest("jane@example.com", "wrong"));
    }

    @Test
    void loginRejectsUserWithoutPassword() {
        User user = activeUser();
        user.setPasswordHash(null);
        when(userRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(user));

        assertUnauthorized(new LoginRequest("jane@example.com", "secret123"));
        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    void loginRejectsSuspendedUser() {
        User user = activeUser();
        user.setStatus(UserStatus.SUSPENDED);
        when(userRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret123", "hashed")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(new LoginRequest("jane@example.com", "secret123")))
                .isInstanceOf(AccountSuspendedException.class);
        verify(tokenService, never()).generateAccessToken(any());
        verify(tokenService, never()).createRefreshToken(any());
        verify(tokenService, never()).createRefreshToken(any(), any());
    }

    @Test
    void refreshRotatesTokenAndIssuesNewTokens() {
        User user = activeUser();
        RefreshToken stored = storedToken(user, LocalDateTime.now().plusDays(1), null);
        when(tokenService.hashToken("old")).thenReturn("old-hash");
        when(refreshTokenRepository.findByTokenHash("old-hash")).thenReturn(Optional.of(stored));
        when(refreshTokenRepository.revokeIfActive(eq(10L), any())).thenReturn(1);
        when(tokenService.generateAccessToken(user)).thenReturn("token");
        when(tokenService.accessTokenTtlSeconds()).thenReturn(900L);
        when(tokenService.createRefreshToken(user, "session")).thenReturn("new");

        AuthTokens tokens = authService.refresh("old");

        assertThat(tokens).isEqualTo(new AuthTokens(new LoginResponse("token", "Bearer", 900), "new"));
        verify(refreshTokenRepository, never()).revokeAllBySessionId(any(), any());
    }

    @Test
    void refreshRejectsMissingToken() {
        assertThatThrownBy(() -> authService.refresh(null)).isInstanceOf(InvalidRefreshTokenException.class);
        assertThatThrownBy(() -> authService.refresh(" ")).isInstanceOf(InvalidRefreshTokenException.class);
        verify(refreshTokenRepository, never()).findByTokenHash(any());
    }

    @Test
    void refreshRejectsUnknownToken() {
        when(tokenService.hashToken("unknown")).thenReturn("unknown-hash");
        when(refreshTokenRepository.findByTokenHash("unknown-hash")).thenReturn(Optional.empty());

        assertRefreshRejected("unknown");
    }

    @Test
    void refreshRejectsExpiredToken() {
        RefreshToken stored = storedToken(activeUser(), LocalDateTime.now().minusMinutes(1), null);
        when(tokenService.hashToken("old")).thenReturn("old-hash");
        when(refreshTokenRepository.findByTokenHash("old-hash")).thenReturn(Optional.of(stored));

        assertRefreshRejected("old");
        verify(refreshTokenRepository, never()).revokeAllBySessionId(any(), any());
    }

    @Test
    void refreshWithRevokedTokenEndsOnlyThatSession() {
        RefreshToken stored = storedToken(activeUser(), LocalDateTime.now().plusDays(1), LocalDateTime.now().minusHours(1));
        when(tokenService.hashToken("old")).thenReturn("old-hash");
        when(refreshTokenRepository.findByTokenHash("old-hash")).thenReturn(Optional.of(stored));

        assertRefreshRejected("old");
        verify(refreshTokenRepository).revokeAllBySessionId(eq("session"), any());
        verify(refreshTokenRepository, never()).revokeAllByUserId(anyLong(), any());
    }

    @Test
    void refreshEndsOnlyThatSessionWhenTokenWasRotatedConcurrently() {
        RefreshToken stored = storedToken(activeUser(), LocalDateTime.now().plusDays(1), null);
        when(tokenService.hashToken("old")).thenReturn("old-hash");
        when(refreshTokenRepository.findByTokenHash("old-hash")).thenReturn(Optional.of(stored));
        when(refreshTokenRepository.revokeIfActive(eq(10L), any())).thenReturn(0);

        assertRefreshRejected("old");
        verify(refreshTokenRepository).revokeAllBySessionId(eq("session"), any());
        verify(refreshTokenRepository, never()).revokeAllByUserId(anyLong(), any());
    }

    @Test
    void refreshRejectsSuspendedUser() {
        User user = activeUser();
        user.setStatus(UserStatus.SUSPENDED);
        RefreshToken stored = storedToken(user, LocalDateTime.now().plusDays(1), null);
        when(tokenService.hashToken("old")).thenReturn("old-hash");
        when(refreshTokenRepository.findByTokenHash("old-hash")).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> authService.refresh("old")).isInstanceOf(AccountSuspendedException.class);
        verify(tokenService, never()).createRefreshToken(any());
        verify(tokenService, never()).createRefreshToken(any(), any());
    }

    @Test
    void logoutRevokesToken() {
        RefreshToken stored = storedToken(activeUser(), LocalDateTime.now().plusDays(1), null);
        when(tokenService.hashToken("old")).thenReturn("old-hash");
        when(refreshTokenRepository.findByTokenHash("old-hash")).thenReturn(Optional.of(stored));

        authService.logout("old");

        verify(refreshTokenRepository).revokeIfActive(eq(10L), any());
    }

    @Test
    void logoutIgnoresMissingOrUnknownToken() {
        when(tokenService.hashToken("unknown")).thenReturn("unknown-hash");
        when(refreshTokenRepository.findByTokenHash("unknown-hash")).thenReturn(Optional.empty());

        authService.logout(null);
        authService.logout(" ");
        authService.logout("unknown");

        verify(refreshTokenRepository, never()).revokeIfActive(anyLong(), any());
    }

    @Test
    void currentUserReturnsAccountDetails() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser()));

        UserResponse response = authService.currentUser(1L);

        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.email()).isEqualTo("jane@example.com");
        assertThat(response.emailVerified()).isFalse();
    }

    @Test
    void currentUserRejectsDeletedAccount() {
        when(userRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.currentUser(1L)).isInstanceOf(AccountNotFoundException.class);
    }

    private void assertRefreshRejected(String rawToken) {
        assertThatThrownBy(() -> authService.refresh(rawToken)).isInstanceOf(InvalidRefreshTokenException.class);
        verify(tokenService, never()).generateAccessToken(any());
        verify(tokenService, never()).createRefreshToken(any());
        verify(tokenService, never()).createRefreshToken(any(), any());
    }

    @Test
    void updateProfileChangesNameAndPhoneNumber() {
        User user = activeUser();
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        UserResponse response = authService.updateProfile(
                1L, new UpdateProfileRequest(" Janet ", " Smith ", "0712345678"));

        assertThat(response.firstName()).isEqualTo("Janet");
        assertThat(response.lastName()).isEqualTo("Smith");
        assertThat(response.phoneNumber()).isEqualTo("+254712345678");
        assertThat(response.email()).isEqualTo("jane@example.com");
        assertThat(response.roles()).containsExactly(Role.TENANT);
    }

    @Test
    void updateProfileAllowsKeepingOwnPhoneNumber() {
        User user = activeUser();
        user.setPhoneNumber("+254712345678");
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        authService.updateProfile(1L, new UpdateProfileRequest("Jane", "Doe", "0712345678"));

        assertThat(user.getPhoneNumber()).isEqualTo("+254712345678");
        verify(userRepository, never()).existsByPhoneNumber(any());
    }

    @Test
    void updateProfileRejectsTakenPhoneNumber() {
        User user = activeUser();
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.existsByPhoneNumber("+254712345678")).thenReturn(true);

        assertThatThrownBy(() -> authService.updateProfile(
                1L, new UpdateProfileRequest("Janet", "Doe", "0712345678")))
                .isInstanceOf(PhoneNumberAlreadyRegisteredException.class);
        assertThat(user.getFirstName()).isEqualTo("Jane");
    }

    @Test
    void updateProfileRejectsSuspendedUser() {
        User user = activeUser();
        user.setStatus(UserStatus.SUSPENDED);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.updateProfile(
                1L, new UpdateProfileRequest("Janet", "Doe", null)))
                .isInstanceOf(AccountSuspendedException.class);
        assertThat(user.getFirstName()).isEqualTo("Jane");
    }

    @Test
    void changePasswordEndsOtherSessionsAndIssuesNewTokens() {
        User user = activeUser();
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret123", "hashed")).thenReturn(true);
        when(passwordEncoder.encode("new-secret123")).thenReturn("new-hashed");
        when(tokenService.generateAccessToken(user)).thenReturn("new-access");
        when(tokenService.createRefreshToken(user)).thenReturn("new-refresh");

        AuthTokens tokens = authService.changePassword(1L, new ChangePasswordRequest("secret123", "new-secret123"));

        assertThat(user.getPasswordHash()).isEqualTo("new-hashed");
        assertThat(tokens.response().accessToken()).isEqualTo("new-access");
        assertThat(tokens.refreshToken()).isEqualTo("new-refresh");
        InOrder order = inOrder(refreshTokenRepository, tokenService);
        order.verify(refreshTokenRepository).revokeAllByUserId(eq(1L), any());
        order.verify(tokenService).createRefreshToken(user);
        verify(passwordResetTokenRepository).markAllUsedByUserId(eq(1L), any());
        verify(emailChangeTokenRepository).markAllUsedByUserId(eq(1L), any());
        verify(eventPublisher).publishEvent(new PasswordUpdated(1L, "jane@example.com", "Jane", "Doe"));
    }

    @Test
    void changePasswordRejectsWrongCurrentPassword() {
        User user = activeUser();
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "hashed")).thenReturn(false);

        assertThatThrownBy(() -> authService.changePassword(1L, new ChangePasswordRequest("wrong", "new-secret123")))
                .isInstanceOf(IncorrectPasswordException.class);
        assertPasswordUnchanged(user);
    }

    @Test
    void changePasswordRejectsSuspendedUser() {
        User user = activeUser();
        user.setStatus(UserStatus.SUSPENDED);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.changePassword(
                1L, new ChangePasswordRequest("secret123", "new-secret123")))
                .isInstanceOf(AccountSuspendedException.class);
        assertPasswordUnchanged(user);
    }

    @Test
    void deleteAccountDeletesUserWithCorrectPassword() {
        User user = activeUser();
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret123", "hashed")).thenReturn(true);

        authService.deleteAccount(1L, "secret123");

        verify(userRepository).delete(user);
    }

    @Test
    void deleteAccountRejectsWrongPassword() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser()));
        when(passwordEncoder.matches("wrong", "hashed")).thenReturn(false);

        assertThatThrownBy(() -> authService.deleteAccount(1L, "wrong"))
                .isInstanceOf(IncorrectPasswordException.class);
        verify(userRepository, never()).delete(any(User.class));
    }

    @Test
    void deleteAccountRejectsSuspendedUser() {
        User user = activeUser();
        user.setStatus(UserStatus.SUSPENDED);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.deleteAccount(1L, "secret123"))
                .isInstanceOf(AccountSuspendedException.class);
        verify(userRepository, never()).delete(any(User.class));
    }

    @Test
    void deleteAccountRejectsAdmin() {
        User user = activeUser();
        user.setRoles(Set.of(Role.ADMIN));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.deleteAccount(1L, "secret123"))
                .isInstanceOf(OwnAdminAccountException.class);
        verify(userRepository, never()).delete(any(User.class));
    }

    private RefreshToken storedToken(User user, LocalDateTime expiresAt, LocalDateTime revokedAt) {
        RefreshToken token = new RefreshToken();
        token.setId(10L);
        token.setUser(user);
        token.setSessionId("session");
        token.setTokenHash("old-hash");
        token.setExpiresAt(expiresAt);
        token.setRevokedAt(revokedAt);
        return token;
    }

    private void assertPasswordUnchanged(User user) {
        assertThat(user.getPasswordHash()).isEqualTo("hashed");
        verify(refreshTokenRepository, never()).revokeAllByUserId(anyLong(), any());
        verify(tokenService, never()).createRefreshToken(any());
        verify(tokenService, never()).createRefreshToken(any(), any());
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    private void assertUnauthorized(LoginRequest request) {
        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(tokenService, never()).generateAccessToken(any());
        verify(tokenService, never()).createRefreshToken(any());
        verify(tokenService, never()).createRefreshToken(any(), any());
    }

    private User activeUser() {
        User user = new User();
        user.setId(1L);
        user.setEmail("jane@example.com");
        user.setPasswordHash("hashed");
        user.setFirstName("Jane");
        user.setLastName("Doe");
        user.setRoles(Set.of(Role.TENANT));
        return user;
    }
}
