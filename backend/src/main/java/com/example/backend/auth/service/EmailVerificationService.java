package com.example.backend.auth.service;

import com.example.backend.auth.entity.EmailVerificationToken;
import com.example.backend.auth.event.EmailVerificationRequested;
import com.example.backend.auth.exception.AccountNotFoundException;
import com.example.backend.auth.exception.EmailLimitReachedException;
import com.example.backend.auth.exception.InvalidEmailVerificationTokenException;
import com.example.backend.auth.repository.EmailVerificationTokenRepository;
import com.example.backend.config.EmailVerificationProperties;
import com.example.backend.user.entity.User;
import com.example.backend.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository emailVerificationTokenRepository;
    private final TokenService tokenService;
    private final EmailVerificationProperties properties;
    private final ApplicationEventPublisher eventPublisher;
    private final EmailLimiter emailLimiter;

    @Transactional
    public void sendLink(User user) {
        String rawToken = tokenService.generateOpaqueToken();
        EmailVerificationToken verificationToken = new EmailVerificationToken();
        verificationToken.setUser(user);
        verificationToken.setTokenHash(tokenService.hashToken(rawToken));
        verificationToken.setExpiresAt(LocalDateTime.now().plus(properties.tokenTtl()));
        emailVerificationTokenRepository.save(verificationToken);

        eventPublisher.publishEvent(new EmailVerificationRequested(
                user.getId(), user.getEmail(), user.getFirstName(), user.getLastName(), rawToken));
    }

    @Transactional
    public Duration resendLink(Long userId) {
        User user = userRepository.findByIdForUpdate(userId).orElseThrow(AccountNotFoundException::new);
        if (user.isEmailVerified()) {
            return emailLimiter.waitAfterSending();
        }

        LocalDateTime now = LocalDateTime.now();
        List<LocalDateTime> sent = emailVerificationTokenRepository.findSentTimes(
                userId, emailLimiter.countedSince(now));
        Duration timeUntilAllowed = emailLimiter.timeUntilAllowed(sent, now);
        if (timeUntilAllowed.isPositive()) {
            throw new EmailLimitReachedException(timeUntilAllowed);
        }

        sendLink(user);
        return emailLimiter.waitAfterSending();
    }

    @Transactional
    public void verify(String rawToken) {
        EmailVerificationToken verificationToken = emailVerificationTokenRepository
                .findByTokenHash(tokenService.hashToken(rawToken))
                .orElseThrow(InvalidEmailVerificationTokenException::new);

        User user = verificationToken.getUser();
        if (user.isEmailVerified()) {
            return;
        }

        if (verificationToken.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new InvalidEmailVerificationTokenException();
        }

        user.setEmailVerified(true);
    }
}
