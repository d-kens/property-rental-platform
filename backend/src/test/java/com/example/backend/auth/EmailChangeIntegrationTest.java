package com.example.backend.auth;

import com.example.backend.TestcontainersConfiguration;
import com.example.backend.notification.client.NovuClient;
import com.example.backend.notification.dto.NovuSubscriber;
import com.example.backend.user.entity.Role;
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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EmailChangeIntegrationTest {

    private static final String UNDO_URL_PREFIX = "http://localhost:4200/undo-email-change?token=";
    private static final String CONFIRM_URL_PREFIX = "http://localhost:4200/confirm-email?token=";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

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
    void linkSentToNewAddressChangesEmailAndWarnsCurrentAddress() throws Exception {
        String accessToken = accessToken();
        changeEmail(accessToken, "new@example.com", "secret123")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.retryAfterSeconds").value(60));
        String token = latestToken(1, "new@example.com");
        assertThat(latestUndoToken(1, "jane@example.com")).isNotEqualTo(token);
        login("jane@example.com", "secret123").andExpect(status().isOk());
        assertPendingEmail(accessToken, "new@example.com");

        confirm(token).andExpect(status().isNoContent());
        assertPendingEmail(accessToken, null);

        login("jane@example.com", "secret123").andExpect(status().isUnauthorized());
        login("new@example.com", "secret123").andExpect(status().isOk());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(jsonPath("$.email").value("new@example.com"))
                .andExpect(jsonPath("$.emailVerified").value(true));
    }

    @Test
    void openingLinkSeveralTimesAtOnceSucceeds() throws Exception {
        changeEmail(accessToken(), "new@example.com", "secret123");
        String token = latestToken(1, "new@example.com");

        try (ExecutorService executor = Executors.newFixedThreadPool(4)) {
            List<Callable<ResultActions>> requests = Collections.nCopies(4, () -> confirm(token));
            for (Future<ResultActions> request : executor.invokeAll(requests)) {
                request.get().andExpect(status().isNoContent());
            }
        }

        login("new@example.com", "secret123").andExpect(status().isOk());
    }

    @Test
    void wrongPasswordSendsNothing() throws Exception {
        changeEmail(accessToken(), "new@example.com", "wrong").andExpect(status().isBadRequest());

        verify(novuClient, after(300).never()).trigger(any(), any(), any());
    }

    @Test
    void takenAddressIsRejected() throws Exception {
        saveOtherUser("taken@example.com");

        changeEmail(accessToken(), "taken@example.com", "secret123").andExpect(status().isConflict());
    }

    @Test
    void addressRegisteredBeforeConfirmingIsRejected() throws Exception {
        changeEmail(accessToken(), "new@example.com", "secret123");
        String token = latestToken(1, "new@example.com");
        saveOtherUser("new@example.com");

        confirm(token).andExpect(status().isConflict());

        login("jane@example.com", "secret123").andExpect(status().isOk());
    }

    @Test
    void askingAgainTooSoonIsRejectedAndLaterRequestCancelsEarlierLink() throws Exception {
        String accessToken = accessToken();
        changeEmail(accessToken, "typo@example.com", "secret123").andExpect(status().isAccepted());
        String first = latestToken(1, "typo@example.com");
        changeEmail(accessToken, "new@example.com", "secret123").andExpect(status().isTooManyRequests());

        jdbcTemplate.update("update email_change_tokens set created_at = created_at - interval 2 minute");
        changeEmail(accessToken, "new@example.com", "secret123").andExpect(status().isAccepted());
        String second = latestToken(2, "new@example.com");

        assertInvalidLink(confirm(first));
        confirm(second).andExpect(status().isNoContent());
    }

    @Test
    void expiredLinkIsRejected() throws Exception {
        changeEmail(accessToken(), "new@example.com", "secret123");
        String token = latestToken(1, "new@example.com");
        jdbcTemplate.update("update email_change_tokens set expires_at = expires_at - interval 2 hour");

        assertInvalidLink(confirm(token));
        assertPendingEmail(accessToken(), null);
    }

    @Test
    void changingPasswordCancelsPendingEmailChange() throws Exception {
        String accessToken = accessToken();
        changeEmail(accessToken, "new@example.com", "secret123");
        String token = latestToken(1, "new@example.com");

        mockMvc.perform(post("/api/auth/change-password").header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword": "secret123", "newPassword": "new-secret123"}
                                """))
                .andExpect(status().isOk());

        assertInvalidLink(confirm(token));
    }

    @Test
    void earlierPasswordResetLinkStopsWorking() throws Exception {
        postJson("/api/auth/forgot-password", "{\"email\": \"jane@example.com\"}").andExpect(status().isAccepted());
        ArgumentCaptor<Map<String, String>> payload = ArgumentCaptor.captor();
        verify(novuClient, timeout(5000)).trigger(eq("PASSWORD_RESET"), any(), payload.capture());
        String resetToken = payload.getValue().get("resetUrl").split("token=")[1];
        changeEmail(accessToken(), "new@example.com", "secret123");
        confirm(latestToken(1, "new@example.com")).andExpect(status().isNoContent());

        postJson("/api/auth/reset-password", """
                {"token": "%s", "newPassword": "other-secret123"}
                """.formatted(resetToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void undoAfterChangeGivesAccountBackToOwner() throws Exception {
        MockHttpServletResponse attacker = login("jane@example.com", "secret123").andReturn().getResponse();
        String accessToken = JsonPath.read(attacker.getContentAsString(), "$.accessToken");
        changeEmail(accessToken, "attacker@example.com", "secret123");
        String undoToken = latestUndoToken(1, "jane@example.com");
        confirm(latestToken(1, "attacker@example.com")).andExpect(status().isNoContent());

        String resetToken = resetTokenFrom(undo(undoToken));

        login("attacker@example.com", "secret123").andExpect(status().isUnauthorized());
        login("jane@example.com", "secret123").andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/refresh").cookie(attacker.getCookie("refresh_token")))
                .andExpect(status().isUnauthorized());
        changeEmail(accessToken, "attacker@example.com", "secret123").andExpect(status().isBadRequest());

        resetPassword(resetToken).andExpect(status().isNoContent());
        login("jane@example.com", "new-secret123").andExpect(status().isOk());
        assertInvalidLink(undo(undoToken));
    }

    @Test
    void undoBeforeChangeCancelsIt() throws Exception {
        changeEmail(accessToken(), "attacker@example.com", "secret123");
        String confirmToken = latestToken(1, "attacker@example.com");

        resetPassword(resetTokenFrom(undo(latestUndoToken(1, "jane@example.com")))).andExpect(status().isNoContent());

        assertInvalidLink(confirm(confirmToken));
        login("jane@example.com", "new-secret123").andExpect(status().isOk());
    }

    @Test
    void undoStillWorksAfterAttackerChangesEmailAgainAndPassword() throws Exception {
        String accessToken = accessToken();
        changeEmail(accessToken, "attacker@example.com", "secret123");
        String ownerUndo = latestUndoToken(1, "jane@example.com");
        confirm(latestToken(1, "attacker@example.com"));
        mockMvc.perform(post("/api/auth/change-password").header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"currentPassword": "secret123", "newPassword": "attacker123"}
                        """)).andExpect(status().isOk());
        jdbcTemplate.update("update email_change_tokens set created_at = created_at - interval 2 minute");
        changeEmail(accessToken, "second@example.com", "attacker123").andExpect(status().isAccepted());
        String attackerUndo = latestUndoToken(2, "attacker@example.com");
        confirm(latestToken(2, "second@example.com")).andExpect(status().isNoContent());

        undo(ownerUndo).andExpect(status().isOk());

        assertInvalidLink(undo(attackerUndo));
        assertThat(userRepository.findById(jane.getId()).orElseThrow().getEmail()).isEqualTo("jane@example.com");
    }

    @Test
    void oldAddressIsReservedUntilUndoLinkExpires() throws Exception {
        changeEmail(accessToken(), "new@example.com", "secret123");
        String undoToken = latestUndoToken(1, "jane@example.com");
        confirm(latestToken(1, "new@example.com")).andExpect(status().isNoContent());

        register("jane@example.com").andExpect(status().isConflict());

        jdbcTemplate.update("update email_change_tokens set undo_expires_at = undo_expires_at - interval 8 day");
        assertInvalidLink(undo(undoToken));
        register("jane@example.com").andExpect(status().isCreated());
    }

    private String latestUndoToken(int emailNumber, String currentEmail) {
        ArgumentCaptor<Map<String, String>> payload = ArgumentCaptor.captor();
        ArgumentCaptor<NovuSubscriber> subscriber = ArgumentCaptor.captor();
        verify(novuClient, timeout(5000).times(emailNumber))
                .trigger(eq("EMAIL_CHANGE_REQUESTED"), subscriber.capture(), payload.capture());
        assertThat(subscriber.getValue()).isEqualTo(
                new NovuSubscriber(jane.getId().toString(), currentEmail, "Jane", "Doe"));
        assertThat(payload.getValue()).containsEntry("firstName", "Jane").containsEntry("expiresInDays", "7");
        String undoUrl = payload.getValue().get("undoUrl");
        assertThat(undoUrl).startsWith(UNDO_URL_PREFIX);
        return undoUrl.substring(UNDO_URL_PREFIX.length());
    }

    private ResultActions undo(String token) throws Exception {
        return postJson("/api/auth/undo-email-change", """
                {"token": "%s"}
                """.formatted(token));
    }

    private String resetTokenFrom(ResultActions undo) throws Exception {
        String body = undo.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.passwordResetToken");
    }

    private ResultActions resetPassword(String token) throws Exception {
        return postJson("/api/auth/reset-password", """
                {"token": "%s", "newPassword": "new-secret123"}
                """.formatted(token));
    }

    private ResultActions register(String email) throws Exception {
        return postJson("/api/auth/register", """
                {"email": "%s", "password": "secret123", "firstName": "John", "lastName": "Doe"}
                """.formatted(email));
    }

    private void saveOtherUser(String email) {
        User other = new User();
        other.setEmail(email);
        other.setFirstName("John");
        other.setLastName("Doe");
        other.setRoles(Set.of(Role.TENANT));
        userRepository.save(other);
    }

    private String latestToken(int emailNumber, String newEmail) {
        ArgumentCaptor<NovuSubscriber> subscriber = ArgumentCaptor.captor();
        ArgumentCaptor<Map<String, String>> payload = ArgumentCaptor.captor();
        verify(novuClient, timeout(5000).times(emailNumber))
                .trigger(eq("EMAIL_CHANGE_CONFIRMATION"), subscriber.capture(), payload.capture());
        assertThat(subscriber.getValue()).isEqualTo(
                new NovuSubscriber(jane.getId() + "-new-email", newEmail, "Jane", "Doe"));
        String confirmUrl = payload.getValue().get("confirmUrl");
        assertThat(confirmUrl).startsWith(CONFIRM_URL_PREFIX);
        return confirmUrl.substring(CONFIRM_URL_PREFIX.length());
    }

    private void assertPendingEmail(String accessToken, String expected) throws Exception {
        mockMvc.perform(get("/api/auth/change-email").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newEmail").value(expected));
    }

    private void assertInvalidLink(ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("This confirmation link is invalid or has expired"));
    }

    private String accessToken() throws Exception {
        String body = login("jane@example.com", "secret123").andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private ResultActions changeEmail(String accessToken, String newEmail, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/change-email")
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"newEmail": "%s", "currentPassword": "%s"}
                        """.formatted(newEmail, password)));
    }

    private ResultActions confirm(String token) throws Exception {
        return postJson("/api/auth/confirm-email-change", """
                {"token": "%s"}
                """.formatted(token));
    }

    private ResultActions login(String email, String password) throws Exception {
        return postJson("/api/auth/login", """
                {"email": "%s", "password": "%s"}
                """.formatted(email, password));
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
