package com.example.backend.auth;

import com.example.backend.auth.dto.LoginRequest;
import com.example.backend.auth.dto.LoginResponse;
import com.example.backend.auth.dto.RegisterRequest;
import com.example.backend.auth.dto.UserResponse;
import com.example.backend.auth.exception.AccountSuspendedException;
import com.example.backend.auth.exception.EmailAlreadyRegisteredException;
import com.example.backend.auth.exception.InvalidCredentialsException;
import com.example.backend.auth.exception.PhoneNumberAlreadyRegisteredException;
import com.example.backend.user.Role;
import com.example.backend.user.User;
import com.example.backend.user.UserRepository;
import com.example.backend.user.UserStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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

        LoginResponse response = authService.login(new LoginRequest("jane@example.com", "secret123"));

        assertThat(response).isEqualTo(new LoginResponse("token", "Bearer", 900));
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
    }

    private void assertUnauthorized(LoginRequest request) {
        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(tokenService, never()).generateAccessToken(any());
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
