package com.example.backend.auth.controller;

import com.example.backend.auth.exception.InvalidPasswordResetTokenException;
import com.example.backend.auth.service.PasswordResetService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PasswordResetController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class})
class PasswordResetControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PasswordResetService passwordResetService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private ActiveAdminAuthorizationManager activeAdmin;

    @Test
    void forgotPasswordIsAcceptedWithoutSignIn() throws Exception {
        when(passwordResetService.requestReset("jane@example.com")).thenReturn(Duration.ofMinutes(1));

        postJson("/api/auth/forgot-password", """
                {"email": "jane@example.com"}
                """)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.retryAfterSeconds").value(60));
    }

    @Test
    void forgotPasswordRejectsInvalidEmail() throws Exception {
        postJson("/api/auth/forgot-password", """
                {"email": "not-an-email"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists());

        verifyNoInteractions(passwordResetService);
    }

    @Test
    void resetPasswordReturnsNoContent() throws Exception {
        postJson("/api/auth/reset-password", """
                {"token": "raw", "newPassword": "new-password"}
                """)
                .andExpect(status().isNoContent());

        verify(passwordResetService).resetPassword("raw", "new-password");
    }

    @Test
    void resetPasswordReturnsFieldErrors() throws Exception {
        postJson("/api/auth/reset-password", """
                {"token": "", "newPassword": "short"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.token").exists())
                .andExpect(jsonPath("$.errors.newPassword").exists());

        verifyNoInteractions(passwordResetService);
    }

    @Test
    void resetPasswordRejectsPasswordOverMaxLength() throws Exception {
        postJson("/api/auth/reset-password", """
                {"token": "raw", "newPassword": "%s"}
                """.formatted("p".repeat(73)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").exists());
    }

    @Test
    void resetPasswordReturnsBadRequestForInvalidLink() throws Exception {
        doThrow(new InvalidPasswordResetTokenException()).when(passwordResetService).resetPassword(any(), any());

        postJson("/api/auth/reset-password", """
                {"token": "raw", "newPassword": "new-password"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("This reset link is invalid or has expired"));
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
