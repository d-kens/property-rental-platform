package com.example.backend.auth.service;

import com.example.backend.auth.entity.PasswordResetToken;
import com.example.backend.auth.event.PasswordResetRequested;
import com.example.backend.auth.event.PasswordUpdated;
import com.example.backend.auth.exception.InvalidPasswordResetTokenException;
import com.example.backend.auth.repository.EmailChangeTokenRepository;
import com.example.backend.auth.repository.PasswordResetTokenRepository;
import com.example.backend.auth.repository.RefreshTokenRepository;
import com.example.backend.config.PasswordResetProperties;
import com.example.backend.user.entity.User;
import com.example.backend.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PasswordResetService {

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final EmailChangeTokenRepository emailChangeTokenRepository;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetProperties properties;
    private final ApplicationEventPublisher eventPublisher;
    private final EmailLimiter emailLimiter;

    @Transactional
    public Duration requestReset(String email) {
        Optional<User> found = userRepository.findByEmailForUpdate(email);
        if (found.isPresent()) {
            sendLinkIfAllowed(found.get());
        }
        return emailLimiter.waitAfterSending();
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
        emailChangeTokenRepository.markAllUsedByUserId(user.getId(), now);

        eventPublisher.publishEvent(new PasswordUpdated(
                user.getId(), user.getEmail(), user.getFirstName(), user.getLastName()));
    }

    @Transactional
    public String createToken(User user) {
        LocalDateTime now = LocalDateTime.now();
        passwordResetTokenRepository.markAllUsedByUserId(user.getId(), now);

        String rawToken = tokenService.generateOpaqueToken();
        PasswordResetToken resetToken = new PasswordResetToken();
        resetToken.setUser(user);
        resetToken.setTokenHash(tokenService.hashToken(rawToken));
        resetToken.setExpiresAt(now.plus(properties.tokenTtl()));
        passwordResetTokenRepository.save(resetToken);
        return rawToken;
    }

    private void sendLinkIfAllowed(User user) {
        LocalDateTime now = LocalDateTime.now();
        List<LocalDateTime> sent = passwordResetTokenRepository.findSentTimes(
                user.getId(), emailLimiter.countedSince(now));
        if (emailLimiter.timeUntilAllowed(sent, now).isPositive()) {
            return;
        }

        String rawToken = createToken(user);
        eventPublisher.publishEvent(new PasswordResetRequested(
                user.getId(), user.getEmail(), user.getFirstName(), user.getLastName(), rawToken));
    }
}
