package com.example.backend.auth;

import com.example.backend.TestcontainersConfiguration;
import com.example.backend.user.User;
import com.example.backend.user.UserRepository;
import com.example.backend.user.UserStatus;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void registerCreatesUser() throws Exception {
        register("jane@example.com", "0712 345 678")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value("jane@example.com"))
                .andExpect(jsonPath("$.phoneNumber").value("+254712345678"))
                .andExpect(jsonPath("$.roles").value(containsInAnyOrder("TENANT")))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(content().string(not(containsString("secret123"))));

        User saved = userRepository.findByEmail("jane@example.com").orElseThrow();
        assertThat(saved.getPasswordHash()).isNotEqualTo("secret123").startsWith("{bcrypt}");
    }

    @Test
    void registerReturnsFieldErrorsForInvalidInput() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "not-an-email", "password": "short", "firstName": "", "lastName": "Doe",
                                 "phoneNumber": "0812345678"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists())
                .andExpect(jsonPath("$.errors.firstName").exists())
                .andExpect(jsonPath("$.errors.phoneNumber").value("must be a valid Kenyan phone number"));
    }

    @Test
    void registerRejectsDuplicateEmail() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());

        register("jane@example.com", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Email is already registered"));
    }

    @Test
    void registerRejectsSamePhoneNumberInDifferentFormat() throws Exception {
        register("jane@example.com", "0712345678").andExpect(status().isCreated());

        register("john@example.com", "+254712345678")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Phone number is already registered"));
    }

    @Test
    void loginReturnsAccessToken() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());

        login("jane@example.com", "secret123")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900));
    }

    @Test
    void loginRejectsWrongPassword() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());

        login("jane@example.com", "wrong-password")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    @Test
    void loginRejectsUnknownEmail() throws Exception {
        login("nobody@example.com", "secret123")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    @Test
    void loginRejectsSuspendedUser() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());
        User user = userRepository.findByEmail("jane@example.com").orElseThrow();
        user.setStatus(UserStatus.SUSPENDED);
        userRepository.save(user);

        login("jane@example.com", "secret123")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Account is suspended"));
    }

    @Test
    void protectedEndpointRequiresToken() throws Exception {
        mockMvc.perform(get("/api/anything"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("WWW-Authenticate"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Authentication is required"));
    }

    @Test
    void protectedEndpointRejectsInvalidToken() throws Exception {
        mockMvc.perform(get("/api/anything").header("Authorization", "Bearer not.a.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid or expired token"));
    }

    @Test
    void protectedEndpointAcceptsTokenFromLogin() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());
        String body = login("jane@example.com", "secret123").andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.accessToken");

        mockMvc.perform(get("/api/anything").header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    private ResultActions register(String email, String phoneNumber) throws Exception {
        String phone = phoneNumber == null ? "null" : "\"" + phoneNumber + "\"";
        return mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "secret123", "firstName": "Jane", "lastName": "Doe",
                         "phoneNumber": %s}
                        """.formatted(email, phone)));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, password)));
    }
}
