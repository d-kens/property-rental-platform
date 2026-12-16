package com.example.backend.auth.controller;

import com.example.backend.auth.exception.AccountNotFoundException;
import com.example.backend.auth.exception.EmailLimitReachedException;
import com.example.backend.auth.exception.InvalidEmailVerificationTokenException;
import com.example.backend.auth.service.EmailVerificationService;
import com.example.backend.config.ActiveAdminAuthorizationManager;
import com.example.backend.config.SecurityConfig;
import com.example.backend.config.SecurityErrorHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EmailVerificationController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class})
class EmailVerificationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EmailVerificationService emailVerificationService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private ActiveAdminAuthorizationManager activeAdmin;

    @Test
    void verifyEmailWorksWithoutSignIn() throws Exception {
        verifyEmail("raw").andExpect(status().isNoContent());

        verify(emailVerificationService).verify("raw");
    }

    @Test
    void verifyEmailRejectsBlankToken() throws Exception {
        verifyEmail("")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.token").exists());

        verifyNoInteractions(emailVerificationService);
    }

    @Test
    void verifyEmailReturnsBadRequestForInvalidLink() throws Exception {
        doThrow(new InvalidEmailVerificationTokenException()).when(emailVerificationService).verify("raw");

        verifyEmail("raw")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("This verification link is invalid or has expired"));
    }

    @Test
    void resendUsesSignedInUser() throws Exception {
        when(emailVerificationService.resendLink(42L)).thenReturn(Duration.ofMinutes(1));

        mockMvc.perform(post("/api/auth/resend-verification").with(jwt().jwt(token -> token.subject("42"))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.retryAfterSeconds").value(60));
    }

    @Test
    void resendTooSoonSaysHowLongToWait() throws Exception {
        when(emailVerificationService.resendLink(42L))
                .thenThrow(new EmailLimitReachedException(Duration.ofSeconds(40)));

        mockMvc.perform(post("/api/auth/resend-verification").with(jwt().jwt(token -> token.subject("42"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.retryAfterSeconds").value(40));
    }

    @Test
    void resendRequiresSignIn() throws Exception {
        mockMvc.perform(post("/api/auth/resend-verification")).andExpect(status().isUnauthorized());

        verifyNoInteractions(emailVerificationService);
    }

    @Test
    void resendReturnsNotFoundForDeletedAccount() throws Exception {
        doThrow(new AccountNotFoundException()).when(emailVerificationService).resendLink(42L);

        mockMvc.perform(post("/api/auth/resend-verification").with(jwt().jwt(token -> token.subject("42"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Account no longer exists"));
    }

    private ResultActions verifyEmail(String token) throws Exception {
        return mockMvc.perform(post("/api/auth/verify-email")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"token": "%s"}
                        """.formatted(token)));
    }
}
