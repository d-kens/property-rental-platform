package com.example.backend.auth;

import com.example.backend.TestcontainersConfiguration;
import com.example.backend.notification.client.NovuClient;
import com.example.backend.notification.dto.NovuSubscriber;
import com.example.backend.user.entity.Role;
import com.example.backend.user.entity.User;
import com.example.backend.user.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;
import java.util.Set;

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
class ChangePasswordIntegrationTest {

    private static final String RESET_URL_PREFIX = "http://localhost:4200/reset-password?token=";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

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
    void changesPasswordAndKeepsOnlyThisDeviceSignedIn() throws Exception {
        MockHttpServletResponse thisDevice = signIn();
        Cookie otherDevice = signIn().getCookie("refresh_token");

        MockHttpServletResponse changed = changePassword(accessToken(thisDevice), "secret123", "new-secret123")
                .andExpect(status().isOk())
                .andReturn().getResponse();

        login("secret123").andExpect(status().isUnauthorized());
        login("new-secret123").andExpect(status().isOk());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + accessToken(changed)))
                .andExpect(status().isOk());
        refresh(changed.getCookie("refresh_token")).andExpect(status().isOk());
        refresh(otherDevice).andExpect(status().isUnauthorized());
    }

    @Test
    void oldDeviceRefreshingDoesNotSignOutThisDevice() throws Exception {
        MockHttpServletResponse thisDevice = signIn();
        Cookie otherDevice = signIn().getCookie("refresh_token");
        MockHttpServletResponse changed = changePassword(accessToken(thisDevice), "secret123", "new-secret123")
                .andExpect(status().isOk())
                .andReturn().getResponse();

        refresh(otherDevice).andExpect(status().isUnauthorized());

        refresh(changed.getCookie("refresh_token")).andExpect(status().isOk());
    }

    @Test
    void sendsPasswordUpdatedEmail() throws Exception {
        changePassword(accessToken(signIn()), "secret123", "new-secret123").andExpect(status().isOk());

        verify(novuClient, timeout(5000)).trigger("UPDATED_PASSWORD",
                new NovuSubscriber(jane.getId().toString(), "jane@example.com", "Jane", "Doe"),
                Map.of("firstName", "Jane"));
    }

    @Test
    void wrongCurrentPasswordChangesNothing() throws Exception {
        MockHttpServletResponse session = signIn();

        changePassword(accessToken(session), "wrong", "new-secret123")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Password is incorrect"));

        login("secret123").andExpect(status().isOk());
        refresh(session.getCookie("refresh_token")).andExpect(status().isOk());
        verify(novuClient, after(300).never()).trigger(eq("UPDATED_PASSWORD"), any(), any());
    }

    @Test
    void earlierResetLinkStopsWorking() throws Exception {
        postJson("/api/auth/forgot-password", "{\"email\": \"jane@example.com\"}").andExpect(status().isAccepted());
        ArgumentCaptor<Map<String, String>> payload = ArgumentCaptor.captor();
        verify(novuClient, timeout(5000)).trigger(eq("PASSWORD_RESET"), any(), payload.capture());
        String resetToken = payload.getValue().get("resetUrl").substring(RESET_URL_PREFIX.length());

        changePassword(accessToken(signIn()), "secret123", "new-secret123").andExpect(status().isOk());

        postJson("/api/auth/reset-password", """
                {"token": "%s", "newPassword": "other-secret123"}
                """.formatted(resetToken))
                .andExpect(status().isBadRequest());
        login("new-secret123").andExpect(status().isOk());
    }

    private MockHttpServletResponse signIn() throws Exception {
        return login("secret123").andExpect(status().isOk()).andReturn().getResponse();
    }

    private String accessToken(MockHttpServletResponse response) throws Exception {
        String token = JsonPath.read(response.getContentAsString(), "$.accessToken");
        assertThat(token).isNotBlank();
        return token;
    }

    private ResultActions changePassword(String accessToken, String currentPassword, String newPassword)
            throws Exception {
        return mockMvc.perform(post("/api/auth/change-password")
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"currentPassword": "%s", "newPassword": "%s"}
                        """.formatted(currentPassword, newPassword)));
    }

    private ResultActions refresh(Cookie cookie) throws Exception {
        return mockMvc.perform(post("/api/auth/refresh").cookie(cookie));
    }

    private ResultActions login(String password) throws Exception {
        return postJson("/api/auth/login", """
                {"email": "jane@example.com", "password": "%s"}
                """.formatted(password));
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
