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
import com.example.backend.common.PhoneNumbers;
import com.example.backend.user.dto.UserResponse;
import com.example.backend.user.entity.Role;
import com.example.backend.user.entity.User;
import com.example.backend.user.entity.UserStatus;
import com.example.backend.user.exception.OwnAdminAccountException;
import com.example.backend.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final EmailChangeTokenRepository emailChangeTokenRepository;
    private final EmailVerificationService emailVerificationService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = request.email();
        if (userRepository.existsByEmail(email)
                || emailChangeTokenRepository.isReserved(email, LocalDateTime.now())) {
            throw new EmailAlreadyRegisteredException();
        }

        String phoneNumber = PhoneNumbers.normalize(request.phoneNumber()).orElse(null);
        if (phoneNumber != null && userRepository.existsByPhoneNumber(phoneNumber)) {
            throw new PhoneNumberAlreadyRegisteredException();
        }

        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        user.setPhoneNumber(phoneNumber);
        user.setRoles(Set.of(Role.TENANT));

        User saved = userRepository.save(user);
        emailVerificationService.sendLink(saved);
        return UserResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public UserResponse currentUser(Long userId) {
        return userRepository.findById(userId)
                .map(UserResponse::from)
                .orElseThrow(AccountNotFoundException::new);
    }

    @Transactional
    public UserResponse updateProfile(Long userId, UpdateProfileRequest request) {
        User user = userRepository.findById(userId).orElseThrow(AccountNotFoundException::new);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountSuspendedException();
        }

        String phoneNumber = PhoneNumbers.normalize(request.phoneNumber()).orElse(null);
        if (phoneNumber != null && !phoneNumber.equals(user.getPhoneNumber())
                && userRepository.existsByPhoneNumber(phoneNumber)) {
            throw new PhoneNumberAlreadyRegisteredException();
        }

        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        user.setPhoneNumber(phoneNumber);
        return UserResponse.from(user);
    }

    @Transactional
    public AuthTokens changePassword(Long userId, ChangePasswordRequest request) {
        User user = userRepository.findById(userId).orElseThrow(AccountNotFoundException::new);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountSuspendedException();
        }
        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new IncorrectPasswordException();
        }

        LocalDateTime now = LocalDateTime.now();
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        refreshTokenRepository.revokeAllByUserId(userId, now);
        passwordResetTokenRepository.markAllUsedByUserId(userId, now);
        emailChangeTokenRepository.markAllUsedByUserId(userId, now);

        eventPublisher.publishEvent(new PasswordUpdated(
                user.getId(), user.getEmail(), user.getFirstName(), user.getLastName()));
        return issueTokens(user, tokenService.createRefreshToken(user));
    }

    @Transactional
    public void deleteAccount(Long userId, String password) {
        User user = userRepository.findById(userId).orElseThrow(AccountNotFoundException::new);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountSuspendedException();
        }
        if (user.getRoles().contains(Role.ADMIN)) {
            throw new OwnAdminAccountException();
        }
        if (user.getPasswordHash() == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new IncorrectPasswordException();
        }
        userRepository.delete(user);
    }

    @Transactional
    public AuthTokens login(LoginRequest request) {
        User user = userRepository.findByEmail(request.email())
                .orElseThrow(InvalidCredentialsException::new);

        if (user.getPasswordHash() == null) {
            throw new InvalidCredentialsException();
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountSuspendedException();
        }

        return issueTokens(user, tokenService.createRefreshToken(user));
    }

    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public AuthTokens refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new InvalidRefreshTokenException();
        }

        RefreshToken refreshToken = refreshTokenRepository
                .findByTokenHash(tokenService.hashToken(rawRefreshToken))
                .orElseThrow(InvalidRefreshTokenException::new);
        User user = refreshToken.getUser();
        LocalDateTime now = LocalDateTime.now();

        if (refreshToken.getRevokedAt() != null) {
            refreshTokenRepository.revokeAllBySessionId(refreshToken.getSessionId(), now);
            throw new InvalidRefreshTokenException();
        }

        if (refreshToken.getExpiresAt().isBefore(now)) {
            throw new InvalidRefreshTokenException();
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountSuspendedException();
        }

        if (refreshTokenRepository.revokeIfActive(refreshToken.getId(), now) == 0) {
            refreshTokenRepository.revokeAllBySessionId(refreshToken.getSessionId(), now);
            throw new InvalidRefreshTokenException();
        }

        return issueTokens(user, tokenService.createRefreshToken(user, refreshToken.getSessionId()));
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }

        refreshTokenRepository.findByTokenHash(tokenService.hashToken(rawRefreshToken))
                .ifPresent(token -> refreshTokenRepository.revokeIfActive(token.getId(), LocalDateTime.now()));
    }

    private AuthTokens issueTokens(User user, String refreshToken) {
        LoginResponse response = new LoginResponse(
                tokenService.generateAccessToken(user), "Bearer", tokenService.accessTokenTtlSeconds());
        return new AuthTokens(response, refreshToken);
    }
}
