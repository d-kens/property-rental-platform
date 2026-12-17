package com.example.backend.auth.controller;

import com.example.backend.TestcontainersConfiguration;
import com.example.backend.auth.entity.RefreshToken;
import com.example.backend.auth.repository.RefreshTokenRepository;
import com.example.backend.auth.service.TokenService;
import com.example.backend.user.entity.User;
import com.example.backend.user.entity.UserStatus;
import com.example.backend.user.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;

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

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private TokenService tokenService;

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
    void loginSetsRefreshTokenCookieAndStoresItsHash() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());

        MvcResult result = login("jane@example.com", "secret123")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn();

        Cookie cookie = result.getResponse().getCookie("refresh_token");
        assertThat(cookie).isNotNull();
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getPath()).isEqualTo("/api/auth");
        assertThat(cookie.getMaxAge()).isEqualTo(604800);

        RefreshToken stored = refreshTokenRepository.findByTokenHash(tokenService.hashToken(cookie.getValue()))
                .orElseThrow();
        assertThat(stored.getRevokedAt()).isNull();
    }

    @Test
    void refreshRotatesTokenAndReturnsWorkingAccessToken() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());
        Cookie loginCookie = loginCookie();

        MvcResult result = refresh(loginCookie)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andReturn();

        Cookie rotatedCookie = result.getResponse().getCookie("refresh_token");
        assertThat(rotatedCookie.getValue()).isNotEqualTo(loginCookie.getValue());
        assertThat(storedToken(loginCookie).getRevokedAt()).isNotNull();
        assertThat(storedToken(rotatedCookie).getRevokedAt()).isNull();

        String token = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
        mockMvc.perform(get("/api/anything").header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    @Test
    void reusingRotatedTokenEndsThatSession() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());
        Cookie loginCookie = loginCookie();
        Cookie rotatedCookie = refresh(loginCookie).andReturn().getResponse().getCookie("refresh_token");

        refresh(loginCookie)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid or expired refresh token"));

        assertThat(storedToken(rotatedCookie).getRevokedAt()).isNotNull();
        refresh(rotatedCookie).andExpect(status().isUnauthorized());
    }

    @Test
    void reusingRotatedTokenKeepsOtherDevicesSignedIn() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());
        Cookie stolen = loginCookie();
        Cookie otherDevice = loginCookie();
        refresh(stolen).andExpect(status().isOk());

        refresh(stolen).andExpect(status().isUnauthorized());

        refresh(otherDevice).andExpect(status().isOk());
    }

    @Test
    void reuseDetectionDoesNotAffectOtherUsers() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());
        register("john@example.com", null).andExpect(status().isCreated());
        Cookie janeCookie = loginCookie();
        Cookie johnCookie = login("john@example.com", "secret123").andReturn().getResponse().getCookie("refresh_token");
        refresh(janeCookie).andExpect(status().isOk());

        refresh(janeCookie).andExpect(status().isUnauthorized());

        assertThat(storedToken(johnCookie).getRevokedAt()).isNull();
        refresh(johnCookie).andExpect(status().isOk());
    }

    @Test
    void refreshRejectsExpiredToken() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());
        Cookie loginCookie = loginCookie();
        RefreshToken stored = storedToken(loginCookie);
        stored.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        refreshTokenRepository.save(stored);

        refresh(loginCookie).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshRejectsMissingCookie() throws Exception {
        mockMvc.perform(post("/api/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid or expired refresh token"));
    }

    @Test
    void logoutRevokesTokenAndClearsCookie() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());
        Cookie loginCookie = loginCookie();

        MvcResult result = mockMvc.perform(post("/api/auth/logout").cookie(loginCookie))
                .andExpect(status().isNoContent())
                .andReturn();

        assertThat(result.getResponse().getCookie("refresh_token").getMaxAge()).isZero();
        assertThat(storedToken(loginCookie).getRevokedAt()).isNotNull();
        refresh(loginCookie).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutOnOneDeviceKeepsOtherDeviceLoggedIn() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());
        Cookie laptopCookie = loginCookie();
        Cookie phoneCookie = loginCookie();

        mockMvc.perform(post("/api/auth/logout").cookie(laptopCookie)).andExpect(status().isNoContent());

        assertThat(storedToken(laptopCookie).getRevokedAt()).isNotNull();
        assertThat(storedToken(phoneCookie).getRevokedAt()).isNull();
        refresh(phoneCookie).andExpect(status().isOk());
    }

    @Test
    void logoutWithoutCookieSucceeds() throws Exception {
        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isNoContent());
    }

    @Test
    void failedLoginDoesNotSetRefreshTokenCookie() throws Exception {
        register("jane@example.com", null).andExpect(status().isCreated());

        login("jane@example.com", "wrong-password")
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Set-Cookie"));
        assertThat(refreshTokenRepository.count()).isZero();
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

    private Cookie loginCookie() throws Exception {
        return login("jane@example.com", "secret123").andReturn().getResponse().getCookie("refresh_token");
    }

    private ResultActions refresh(Cookie cookie) throws Exception {
        return mockMvc.perform(post("/api/auth/refresh").cookie(cookie));
    }

    private RefreshToken storedToken(Cookie cookie) {
        return refreshTokenRepository.findByTokenHash(tokenService.hashToken(cookie.getValue())).orElseThrow();
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, password)));
    }
}
