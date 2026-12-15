package com.example.backend.auth;

import com.example.backend.TestcontainersConfiguration;
import com.example.backend.auth.entity.EmailVerificationToken;
import com.example.backend.auth.repository.EmailVerificationTokenRepository;
import com.example.backend.auth.service.TokenService;
import com.example.backend.notification.client.NovuClient;
import com.example.backend.notification.dto.NovuSubscriber;
import com.example.backend.notification.exception.NovuTriggerException;
import com.example.backend.user.entity.User;
import com.example.backend.user.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EmailVerificationIntegrationTest {

    private static final String VERIFY_URL_PREFIX = "http://localhost:4200/verify-email?token=";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EmailVerificationTokenRepository emailVerificationTokenRepository;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private NovuClient novuClient;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void signUpEmailsLinkAndStoresOnlyTokenHash() throws Exception {
        register().andExpect(status().isCreated()).andExpect(jsonPath("$.emailVerified").value(false));

        ArgumentCaptor<Map<String, String>> payload = ArgumentCaptor.captor();
        verify(novuClient, timeout(5000)).trigger(eq("EMAIL_VERIFICATION"),
                eq(new NovuSubscriber(jane().getId().toString(), "jane@example.com", "Jane", "Doe")), payload.capture());
        assertThat(payload.getValue()).containsEntry("firstName", "Jane").containsEntry("expiresInHours", "24");

        String rawToken = tokenIn(payload.getValue());
        assertThat(emailVerificationTokenRepository.findByTokenHash(rawToken)).isEmpty();
        assertThat(storedToken(rawToken).getExpiresAt())
                .isCloseTo(LocalDateTime.now().plusHours(24), within(Duration.ofSeconds(30)));
    }

    @Test
    void signUpSucceedsWhenNovuFails() throws Exception {
        doThrow(new NovuTriggerException("EMAIL_VERIFICATION", "error")).when(novuClient).trigger(any(), any(), any());

        register().andExpect(status().isCreated());

        verify(novuClient, timeout(5000)).trigger(any(), any(), any());
    }

    @Test
    void linkVerifiesEmailAndCanBeOpenedAgain() throws Exception {
        register();
        String token = latestToken(1);

        verifyEmail(token).andExpect(status().isNoContent());
        assertThat(jane().isEmailVerified()).isTrue();

        verifyEmail(token).andExpect(status().isNoContent());
    }

    @Test
    void expiredLinkIsRejected() throws Exception {
        register();
        String token = latestToken(1);
        EmailVerificationToken stored = storedToken(token);
        stored.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        emailVerificationTokenRepository.save(stored);

        assertInvalidLink(verifyEmail(token));
        assertThat(jane().isEmailVerified()).isFalse();
    }

    @Test
    void unknownLinkIsRejected() throws Exception {
        assertInvalidLink(verifyEmail("unknown"));
    }

    @Test
    void resendEmailsAnotherWorkingLink() throws Exception {
        register();
        String first = latestToken(1);
        letMinutesPass(2);

        resend(accessToken())
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.retryAfterSeconds").value(60));

        String second = latestToken(2);
        assertThat(second).isNotEqualTo(first);
        verifyEmail(second).andExpect(status().isNoContent());
        assertThat(jane().isEmailVerified()).isTrue();
    }

    @Test
    void resendRightAfterSignUpSaysHowLongToWait() throws Exception {
        register();
        latestToken(1);

        resend(accessToken())
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.retryAfterSeconds").value(allOf(greaterThan(0), lessThanOrEqualTo(60))));

        verify(novuClient, after(300).times(1)).trigger(any(), any(), any());
    }

    @Test
    void resendDoesNothingOnceVerified() throws Exception {
        register();
        verifyEmail(latestToken(1)).andExpect(status().isNoContent());

        resend(accessToken()).andExpect(status().isAccepted());

        verify(novuClient, after(300).times(1)).trigger(any(), any(), any());
    }

    @Test
    void resendRequiresSignIn() throws Exception {
        mockMvc.perform(post("/api/auth/resend-verification")).andExpect(status().isUnauthorized());
    }

    @Test
    void meShowsWhetherEmailIsVerified() throws Exception {
        register();
        String accessToken = accessToken();
        me(accessToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("jane@example.com"))
                .andExpect(jsonPath("$.emailVerified").value(false))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        verifyEmail(latestToken(1));

        me(accessToken).andExpect(jsonPath("$.emailVerified").value(true));
    }

    @Test
    void meRequiresSignIn() throws Exception {
        mockMvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void meReturnsNotFoundForDeletedAccount() throws Exception {
        register();
        String accessToken = accessToken();
        userRepository.deleteAll();

        me(accessToken).andExpect(status().isNotFound());
    }

    private User jane() {
        return userRepository.findByEmail("jane@example.com").orElseThrow();
    }

    private String latestToken(int emailNumber) {
        ArgumentCaptor<Map<String, String>> payload = ArgumentCaptor.captor();
        verify(novuClient, timeout(5000).times(emailNumber)).trigger(eq("EMAIL_VERIFICATION"), any(), payload.capture());
        return tokenIn(payload.getAllValues().getLast());
    }

    private String tokenIn(Map<String, String> payload) {
        String verifyUrl = payload.get("verifyUrl");
        assertThat(verifyUrl).startsWith(VERIFY_URL_PREFIX);
        return verifyUrl.substring(VERIFY_URL_PREFIX.length());
    }

    private EmailVerificationToken storedToken(String rawToken) {
        return emailVerificationTokenRepository.findByTokenHash(tokenService.hashToken(rawToken)).orElseThrow();
    }

    private void assertInvalidLink(ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("This verification link is invalid or has expired"));
    }

    private String accessToken() throws Exception {
        String body = postJson("/api/auth/login", """
                {"email": "jane@example.com", "password": "secret123"}
                """).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private ResultActions register() throws Exception {
        return postJson("/api/auth/register", """
                {"email": "jane@example.com", "password": "secret123", "firstName": "Jane", "lastName": "Doe"}
                """);
    }

    private ResultActions verifyEmail(String token) throws Exception {
        return postJson("/api/auth/verify-email", """
                {"token": "%s"}
                """.formatted(token));
    }

    private ResultActions resend(String accessToken) throws Exception {
        return mockMvc.perform(post("/api/auth/resend-verification").header("Authorization", "Bearer " + accessToken));
    }

    private ResultActions me(String accessToken) throws Exception {
        return mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + accessToken));
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void letMinutesPass(int minutes) {
        jdbcTemplate.update("update email_verification_tokens set created_at = created_at - interval ? minute", minutes);
    }
}
