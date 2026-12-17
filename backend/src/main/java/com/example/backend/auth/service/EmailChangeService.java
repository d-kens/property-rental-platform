package com.example.backend.auth.service;

import com.example.backend.auth.dto.ChangeEmailRequest;
import com.example.backend.auth.dto.PendingEmailChangeResponse;
import com.example.backend.auth.entity.EmailChangeToken;
import com.example.backend.auth.event.EmailChangeRequested;
import com.example.backend.auth.exception.AccountNotFoundException;
import com.example.backend.auth.exception.AccountSuspendedException;
import com.example.backend.auth.exception.EmailAlreadyRegisteredException;
import com.example.backend.auth.exception.EmailLimitReachedException;
import com.example.backend.auth.exception.IncorrectPasswordException;
import com.example.backend.auth.exception.InvalidEmailChangeTokenException;
import com.example.backend.auth.repository.EmailChangeTokenRepository;
import com.example.backend.auth.repository.PasswordResetTokenRepository;
import com.example.backend.auth.repository.RefreshTokenRepository;
import com.example.backend.config.EmailChangeProperties;
import com.example.backend.user.entity.User;
import com.example.backend.user.entity.UserStatus;
import com.example.backend.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class EmailChangeService {

    private final UserRepository userRepository;
    private final EmailChangeTokenRepository emailChangeTokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordResetService passwordResetService;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;
    private final EmailChangeProperties properties;
    private final ApplicationEventPublisher eventPublisher;
    private final EmailLimiter emailLimiter;

    @Transactional
    public Duration requestChange(Long userId, ChangeEmailRequest request) {
        User user = userRepository.findByIdForUpdate(userId).orElseThrow(AccountNotFoundException::new);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountSuspendedException();
        }
        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new IncorrectPasswordException();
        }

        LocalDateTime now = LocalDateTime.now();
        if (isTaken(request.newEmail(), userId, now)) {
            throw new EmailAlreadyRegisteredException();
        }

        List<LocalDateTime> sent = emailChangeTokenRepository.findSentTimes(userId, emailLimiter.countedSince(now));
        Duration timeUntilAllowed = emailLimiter.timeUntilAllowed(sent, now);
        if (timeUntilAllowed.isPositive()) {
            throw new EmailLimitReachedException(timeUntilAllowed);
        }

        emailChangeTokenRepository.markAllUsedByUserId(userId, now);

        String rawToken = tokenService.generateOpaqueToken();
        String rawUndoToken = tokenService.generateOpaqueToken();
        EmailChangeToken changeToken = new EmailChangeToken();
        changeToken.setUser(user);
        changeToken.setOldEmail(user.getEmail());
        changeToken.setNewEmail(request.newEmail());
        changeToken.setTokenHash(tokenService.hashToken(rawToken));
        changeToken.setExpiresAt(now.plus(properties.tokenTtl()));
        changeToken.setUndoTokenHash(tokenService.hashToken(rawUndoToken));
        changeToken.setUndoExpiresAt(now.plus(properties.undoTokenTtl()));
        emailChangeTokenRepository.save(changeToken);

        eventPublisher.publishEvent(new EmailChangeRequested(
                user.getId(), user.getEmail(), request.newEmail(),
                user.getFirstName(), user.getLastName(), rawToken, rawUndoToken));
        return emailLimiter.waitAfterSending();
    }

    @Transactional(readOnly = true)
    public PendingEmailChangeResponse pendingChange(Long userId) {
        return new PendingEmailChangeResponse(
                emailChangeTokenRepository.findPendingEmail(userId, LocalDateTime.now()).orElse(null));
    }

    @Transactional
    public void confirmChange(String rawToken) {
        EmailChangeToken changeToken = emailChangeTokenRepository
                .findByTokenHash(tokenService.hashToken(rawToken))
                .orElseThrow(InvalidEmailChangeTokenException::new);
        User user = userRepository.findByIdForUpdate(changeToken.getUser().getId())
                .orElseThrow(InvalidEmailChangeTokenException::new);
        String newEmail = changeToken.getNewEmail();
        if (user.getEmail().equals(newEmail)) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        if (changeToken.getExpiresAt().isBefore(now)) {
            throw new InvalidEmailChangeTokenException();
        }
        if (emailChangeTokenRepository.markUsedIfUnused(changeToken.getId(), now) == 0) {
            throw new InvalidEmailChangeTokenException();
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountSuspendedException();
        }
        if (isTaken(newEmail, user.getId(), now)) {
            throw new EmailAlreadyRegisteredException();
        }

        passwordResetTokenRepository.markAllUsedByUserId(user.getId(), now);
        user.setEmail(newEmail);
        user.setEmailVerified(true);
    }

    @Transactional
    public String undoChange(String rawUndoToken) {
        EmailChangeToken changeToken = emailChangeTokenRepository
                .findByUndoTokenHash(tokenService.hashToken(rawUndoToken))
                .orElseThrow(InvalidEmailChangeTokenException::new);
        User user = userRepository.findByIdForUpdate(changeToken.getUser().getId())
                .orElseThrow(InvalidEmailChangeTokenException::new);

        LocalDateTime now = LocalDateTime.now();
        if (changeToken.getUndoExpiresAt().isBefore(now)) {
            throw new InvalidEmailChangeTokenException();
        }
        if (emailChangeTokenRepository.markUndoneIfNotUndone(changeToken.getId(), now) == 0) {
            throw new InvalidEmailChangeTokenException();
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountSuspendedException();
        }

        emailChangeTokenRepository.markLaterChangesUndone(user.getId(), changeToken.getId(), now);
        emailChangeTokenRepository.markAllUsedByUserId(user.getId(), now);
        refreshTokenRepository.revokeAllByUserId(user.getId(), now);

        user.setEmail(changeToken.getOldEmail());
        user.setEmailVerified(true);
        user.setPasswordHash(null);
        return passwordResetService.createToken(user);
    }

    private boolean isTaken(String email, Long userId, LocalDateTime now) {
        return userRepository.existsByEmail(email)
                || emailChangeTokenRepository.isReservedByAnotherUser(email, userId, now);
    }
}
