package com.example.backend.auth;

import com.example.backend.auth.exception.AccountNotFoundException;
import com.example.backend.auth.exception.InvalidEmailVerificationTokenException;
import com.example.backend.config.EmailVerificationProperties;
import com.example.backend.user.User;
import com.example.backend.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository emailVerificationTokenRepository;
    private final TokenService tokenService;
    private final EmailVerificationProperties properties;
    private final ApplicationEventPublisher eventPublisher;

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
    public void resendLink(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(AccountNotFoundException::new);
        if (user.isEmailVerified()) {
            return;
        }
        sendLink(user);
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
