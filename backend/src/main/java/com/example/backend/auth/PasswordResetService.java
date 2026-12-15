package com.example.backend.auth;

import com.example.backend.auth.exception.InvalidPasswordResetTokenException;
import com.example.backend.config.PasswordResetProperties;
import com.example.backend.user.User;
import com.example.backend.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PasswordResetService {

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetProperties properties;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public void requestReset(String email) {
        Optional<User> found = userRepository.findByEmail(email);
        if (found.isEmpty()) {
            return;
        }

        User user = found.get();
        LocalDateTime now = LocalDateTime.now();
        passwordResetTokenRepository.markAllUsedByUserId(user.getId(), now);

        String rawToken = tokenService.generateOpaqueToken();
        PasswordResetToken resetToken = new PasswordResetToken();
        resetToken.setUser(user);
        resetToken.setTokenHash(tokenService.hashToken(rawToken));
        resetToken.setExpiresAt(now.plus(properties.tokenTtl()));
        passwordResetTokenRepository.save(resetToken);

        eventPublisher.publishEvent(new PasswordResetRequested(
                user.getId(), user.getEmail(), user.getFirstName(), user.getLastName(), rawToken));
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        PasswordResetToken resetToken = passwordResetTokenRepository
                .findByTokenHash(tokenService.hashToken(rawToken))
                .orElseThrow(InvalidPasswordResetTokenException::new);
        LocalDateTime now = LocalDateTime.now();

        if (resetToken.getExpiresAt().isBefore(now)) {
            throw new InvalidPasswordResetTokenException();
        }

        if (passwordResetTokenRepository.markUsedIfUnused(resetToken.getId(), now) == 0) {
            throw new InvalidPasswordResetTokenException();
        }

        User user = resetToken.getUser();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        refreshTokenRepository.revokeAllByUserId(user.getId(), now);

        eventPublisher.publishEvent(new PasswordUpdated(
                user.getId(), user.getEmail(), user.getFirstName(), user.getLastName()));
    }
}
