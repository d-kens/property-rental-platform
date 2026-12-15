package com.example.backend.auth;

import com.example.backend.TestcontainersConfiguration;
import com.example.backend.auth.entity.PasswordResetToken;
import com.example.backend.auth.repository.PasswordResetTokenRepository;
import com.example.backend.auth.service.TokenService;
import com.example.backend.notification.client.NovuClient;
import com.example.backend.notification.dto.NovuSubscriber;
import com.example.backend.notification.exception.NovuTriggerException;
import com.example.backend.user.entity.Role;
import com.example.backend.user.entity.User;
import com.example.backend.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PasswordResetIntegrationTest {

    private static final String RESET_URL_PREFIX = "http://localhost:4200/reset-password?token=";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private NovuClient novuClient;

    private User jane;

    @BeforeEach
    void createUser() {
        userRepository.deleteAll();
        jane = new User();
        jane.setEmail("jane@example.com");
        jane.setPasswordHash(passwordEncoder.encode("secret123"));
        jane.setFirstName("Jane");
        jane.setLastName("Doe");
        jane.setRoles(Set.of(Role.TENANT));
        jane = userRepository.save(jane);
    }

    @Test
    void forgotPasswordEmailsLinkAndStoresOnlyTokenHash() throws Exception {
        forgotPassword("jane@example.com")
                .andExpect(status().isAccepted())
                .andExpect(content().json("{\"retryAfterSeconds\": 60}", JsonCompareMode.STRICT));

        ArgumentCaptor<Map<String, String>> payload = ArgumentCaptor.captor();
        verify(novuClient, timeout(5000)).trigger(eq("PASSWORD_RESET"),
                eq(new NovuSubscriber(jane.getId().toString(), "jane@example.com", "Jane", "Doe")), payload.capture());
        assertThat(payload.getValue()).containsEntry("firstName", "Jane").containsEntry("expiresInMinutes", "30");

        String rawToken = payload.getValue().get("resetUrl").substring(RESET_URL_PREFIX.length());
        assertThat(passwordResetTokenRepository.findByTokenHash(rawToken)).isEmpty();
        PasswordResetToken stored = storedToken(rawToken);
        assertThat(stored.getUsedAt()).isNull();
        assertThat(stored.getExpiresAt())
                .isCloseTo(LocalDateTime.now().plusMinutes(30), within(Duration.ofSeconds(30)));
    }

    @Test
    void forgotPasswordGivesSameResponseForUnknownEmail() throws Exception {
        forgotPassword("nobody@example.com")
                .andExpect(status().isAccepted())
                .andExpect(content().json("{\"retryAfterSeconds\": 60}", JsonCompareMode.STRICT));

        assertThat(passwordResetTokenRepository.count()).isZero();
        verify(novuClient, after(300).never()).trigger(any(), any(), any());
    }

    @Test
    void forgotPasswordSucceedsWhenNovuFails() throws Exception {
        doThrow(new NovuTriggerException("PASSWORD_RESET", "error")).when(novuClient).trigger(any(), any(), any());

        forgotPassword("jane@example.com").andExpect(status().isAccepted());

        verify(novuClient, timeout(5000)).trigger(any(), any(), any());
    }

    @Test
    void forgotPasswordRejectsInvalidEmail() throws Exception {
        forgotPassword("not-an-email")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists());
    }

    @Test
    void resetPasswordChangesPasswordAndRevokesSessions() throws Exception {
        Cookie session = login("secret123").andExpect(status().isOk()).andReturn().getResponse().getCookie("refresh_token");

        resetPassword(requestToken(1), "new-secret123").andExpect(status().isNoContent());

        login("secret123").andExpect(status().isUnauthorized());
        login("new-secret123").andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/refresh").cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void resetPasswordSendsUpdatedEmail() throws Exception {
        resetPassword(requestToken(1), "new-secret123").andExpect(status().isNoContent());

        verify(novuClient, timeout(5000)).trigger("PASSWORD_UPDATED",
                new NovuSubscriber(jane.getId().toString(), "jane@example.com", "Jane", "Doe"),
                Map.of("firstName", "Jane"));
    }

    @Test
    void failedResetDoesNotSendUpdatedEmail() throws Exception {
        assertInvalidLink(resetPassword("unknown", "new-secret123"));

        verify(novuClient, after(300).never()).trigger(eq("PASSWORD_UPDATED"), any(), any());
    }

    @Test
    void resetPasswordSucceedsWhenUpdatedEmailFails() throws Exception {
        String token = requestToken(1);
        doThrow(new NovuTriggerException("PASSWORD_UPDATED", "error"))
                .when(novuClient).trigger(eq("PASSWORD_UPDATED"), any(), any());

        resetPassword(token, "new-secret123").andExpect(status().isNoContent());

        verify(novuClient, timeout(5000)).trigger(eq("PASSWORD_UPDATED"), any(), any());
        login("new-secret123").andExpect(status().isOk());
    }

    @Test
    void resetLinkWorksOnlyOnce() throws Exception {
        String token = requestToken(1);
        resetPassword(token, "new-secret123").andExpect(status().isNoContent());

        assertInvalidLink(resetPassword(token, "other-secret123"));

        login("new-secret123").andExpect(status().isOk());
    }

    @Test
    void newRequestInvalidatesEarlierLink() throws Exception {
        String first = requestToken(1);
        letMinutesPass(2);
        String second = requestToken(2);

        assertInvalidLink(resetPassword(first, "new-secret123"));
        resetPassword(second, "new-secret123").andExpect(status().isNoContent());
    }

    @Test
    void askingAgainTooSoonSendsNothingAndKeepsEarlierLink() throws Exception {
        String first = requestToken(1);

        forgotPassword("jane@example.com")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.retryAfterSeconds").value(60));

        verify(novuClient, after(300).times(1)).trigger(any(), any(), any());
        resetPassword(first, "new-secret123").andExpect(status().isNoContent());
    }

    @Test
    void sendsAtMostFiveAnHour() throws Exception {
        for (int i = 1; i <= 5; i++) {
            requestToken(i);
            letMinutesPass(2);
        }

        forgotPassword("jane@example.com").andExpect(status().isAccepted());
        verify(novuClient, after(300).times(5)).trigger(any(), any(), any());

        letMinutesPass(60);
        requestToken(6);
    }

    @Test
    void requestsAtTheSameMomentSendOneEmail() throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
            List<Callable<ResultActions>> requests = Collections.nCopies(8, () -> forgotPassword("jane@example.com"));
            for (Future<ResultActions> request : executor.invokeAll(requests)) {
                request.get().andExpect(status().isAccepted());
            }
        }

        verify(novuClient, after(500).times(1)).trigger(any(), any(), any());
        assertThat(passwordResetTokenRepository.count()).isEqualTo(1);
    }

    @Test
    void resetPasswordRejectsExpiredToken() throws Exception {
        String token = requestToken(1);
        PasswordResetToken stored = storedToken(token);
        stored.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        passwordResetTokenRepository.save(stored);

        assertInvalidLink(resetPassword(token, "new-secret123"));
        login("secret123").andExpect(status().isOk());
    }

    @Test
    void resetPasswordRejectsUnknownToken() throws Exception {
        assertInvalidLink(resetPassword("unknown", "new-secret123"));
    }

    @Test
    void weakPasswordDoesNotUseUpTheLink() throws Exception {
        String token = requestToken(1);

        resetPassword(token, "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").exists());

        resetPassword(token, "new-secret123").andExpect(status().isNoContent());
    }

    private String requestToken(int requestNumber) throws Exception {
        forgotPassword("jane@example.com").andExpect(status().isAccepted());
        ArgumentCaptor<Map<String, String>> payload = ArgumentCaptor.captor();
        verify(novuClient, timeout(5000).times(requestNumber)).trigger(eq("PASSWORD_RESET"), any(), payload.capture());
        List<Map<String, String>> payloads = payload.getAllValues();
        return payloads.getLast().get("resetUrl").substring(RESET_URL_PREFIX.length());
    }

    private PasswordResetToken storedToken(String rawToken) {
        return passwordResetTokenRepository.findByTokenHash(tokenService.hashToken(rawToken)).orElseThrow();
    }

    private void assertInvalidLink(ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("This reset link is invalid or has expired"));
    }

    private ResultActions forgotPassword(String email) throws Exception {
        return postJson("/api/auth/forgot-password", """
                {"email": "%s"}
                """.formatted(email));
    }

    private ResultActions resetPassword(String token, String newPassword) throws Exception {
        return postJson("/api/auth/reset-password", """
                {"token": "%s", "newPassword": "%s"}
                """.formatted(token, newPassword));
    }

    private ResultActions login(String password) throws Exception {
        return postJson("/api/auth/login", """
                {"email": "jane@example.com", "password": "%s"}
                """.formatted(password));
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void letMinutesPass(int minutes) {
        jdbcTemplate.update("update password_reset_tokens set created_at = created_at - interval ? minute", minutes);
    }
}
