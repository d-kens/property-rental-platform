package com.example.backend.auth.controller;

import com.example.backend.auth.dto.ChangeEmailRequest;
import com.example.backend.auth.dto.PendingEmailChangeResponse;
import com.example.backend.auth.exception.EmailAlreadyRegisteredException;
import com.example.backend.auth.exception.EmailLimitReachedException;
import com.example.backend.auth.exception.IncorrectPasswordException;
import com.example.backend.auth.exception.InvalidEmailChangeTokenException;
import com.example.backend.auth.service.EmailChangeService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EmailChangeController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class})
class EmailChangeControllerTest {

    private static final String VALID_BODY = """
            {"newEmail": "new@example.com", "currentPassword": "secret123"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EmailChangeService emailChangeService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private ActiveAdminAuthorizationManager activeAdmin;

    @Test
    void changeEmailUsesSignedInUser() throws Exception {
        when(emailChangeService.requestChange(42L, new ChangeEmailRequest("new@example.com", "secret123")))
                .thenReturn(Duration.ofMinutes(1));

        changeEmail(VALID_BODY)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.retryAfterSeconds").value(60));
    }

    @Test
    void changeEmailReturnsFieldErrors() throws Exception {
        changeEmail("""
                {"newEmail": "not-an-email", "currentPassword": ""}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newEmail").exists())
                .andExpect(jsonPath("$.errors.currentPassword").exists());

        verifyNoInteractions(emailChangeService);
    }

    @Test
    void changeEmailReturnsBadRequestForWrongPassword() throws Exception {
        when(emailChangeService.requestChange(any(), any())).thenThrow(new IncorrectPasswordException());

        changeEmail(VALID_BODY)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Password is incorrect"));
    }

    @Test
    void changeEmailReturnsConflictForTakenEmail() throws Exception {
        when(emailChangeService.requestChange(any(), any())).thenThrow(new EmailAlreadyRegisteredException());

        changeEmail(VALID_BODY).andExpect(status().isConflict());
    }

    @Test
    void changeEmailTooSoonSaysHowLongToWait() throws Exception {
        when(emailChangeService.requestChange(any(), any()))
                .thenThrow(new EmailLimitReachedException(Duration.ofSeconds(40)));

        changeEmail(VALID_BODY)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.retryAfterSeconds").value(40));
    }

    @Test
    void changeEmailRequiresSignIn() throws Exception {
        mockMvc.perform(post("/api/auth/change-email").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(emailChangeService);
    }

    @Test
    void pendingChangeUsesSignedInUser() throws Exception {
        when(emailChangeService.pendingChange(42L)).thenReturn(new PendingEmailChangeResponse("new@example.com"));

        mockMvc.perform(get("/api/auth/change-email").with(jwt().jwt(token -> token.subject("42"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newEmail").value("new@example.com"));
    }

    @Test
    void pendingChangeRequiresSignIn() throws Exception {
        mockMvc.perform(get("/api/auth/change-email")).andExpect(status().isUnauthorized());
    }

    @Test
    void confirmWorksWithoutSignIn() throws Exception {
        confirm("raw").andExpect(status().isNoContent());

        verify(emailChangeService).confirmChange("raw");
    }

    @Test
    void confirmRejectsBlankToken() throws Exception {
        confirm("").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.token").exists());

        verifyNoInteractions(emailChangeService);
    }

    @Test
    void confirmReturnsBadRequestForInvalidLink() throws Exception {
        doThrow(new InvalidEmailChangeTokenException()).when(emailChangeService).confirmChange("raw");

        confirm("raw")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("This confirmation link is invalid or has expired"));
    }

    @Test
    void undoWorksWithoutSignInAndReturnsPasswordResetToken() throws Exception {
        when(emailChangeService.undoChange("undo")).thenReturn("reset");

        undo("undo").andExpect(status().isOk()).andExpect(jsonPath("$.passwordResetToken").value("reset"));
    }

    @Test
    void undoRejectsBlankToken() throws Exception {
        undo("").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.token").exists());

        verifyNoInteractions(emailChangeService);
    }

    @Test
    void undoReturnsBadRequestForInvalidLink() throws Exception {
        when(emailChangeService.undoChange("undo")).thenThrow(new InvalidEmailChangeTokenException());

        undo("undo").andExpect(status().isBadRequest());
    }

    private ResultActions undo(String token) throws Exception {
        return mockMvc.perform(post("/api/auth/undo-email-change")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"token": "%s"}
                        """.formatted(token)));
    }

    private ResultActions changeEmail(String body) throws Exception {
        return mockMvc.perform(post("/api/auth/change-email").with(jwt().jwt(token -> token.subject("42")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions confirm(String token) throws Exception {
        return mockMvc.perform(post("/api/auth/confirm-email-change")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"token": "%s"}
                        """.formatted(token)));
    }
}
