package com.example.backend.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

@Configuration
@EnableAsync
@EnableConfigurationProperties({
        PasswordResetProperties.class, EmailVerificationProperties.class, EmailChangeProperties.class,
        EmailLimitProperties.class})
public class AuthEmailConfig {
}
