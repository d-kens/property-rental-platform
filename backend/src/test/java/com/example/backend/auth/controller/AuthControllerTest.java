package com.example.backend.auth.controller;

import com.example.backend.auth.dto.AuthTokens;
import com.example.backend.auth.dto.ChangePasswordRequest;
import com.example.backend.auth.dto.LoginRequest;
import com.example.backend.auth.dto.LoginResponse;
import com.example.backend.auth.dto.RegisterRequest;
import com.example.backend.auth.dto.UpdateProfileRequest;
import com.example.backend.auth.exception.AccountSuspendedException;
import com.example.backend.auth.exception.EmailAlreadyRegisteredException;
import com.example.backend.auth.exception.IncorrectPasswordException;
import com.example.backend.auth.exception.InvalidCredentialsException;
import com.example.backend.auth.exception.InvalidRefreshTokenException;
import com.example.backend.auth.exception.PhoneNumberAlreadyRegisteredException;
import com.example.backend.auth.service.AuthService;
import com.example.backend.config.ActiveAdminAuthorizationManager;
import com.example.backend.config.SecurityConfig;
import com.example.backend.config.SecurityErrorHandler;
import com.example.backend.user.dto.UserResponse;
import com.example.backend.user.entity.Role;
import com.example.backend.user.entity.UserStatus;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class, RefreshTokenCookies.class})
class AuthControllerTest {

    private static final String VALID_REGISTER_BODY = """
            {"email": "jane@example.com", "password": "secret123", "firstName": "Jane", "lastName": "Doe",
             "phoneNumber": "0712345678"}
            """;

    private static final String VALID_LOGIN_BODY = """
            {"email": "jane@example.com", "password": "secret123"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private ActiveAdminAuthorizationManager activeAdmin;

    @Test
    void registerReturnsCreatedUser() throws Exception {
        when(authService.register(any(RegisterRequest.class))).thenReturn(new UserResponse(
                1L, "jane@example.com", "Jane", "Doe", "+254712345678",
                Set.of(Role.TENANT), UserStatus.ACTIVE, false, LocalDateTime.of(2026, 12, 14, 10, 0)));

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(VALID_REGISTER_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.email").value("jane@example.com"))
                .andExpect(jsonPath("$.phoneNumber").value("+254712345678"))
                .andExpect(jsonPath("$.roles[0]").value("TENANT"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.emailVerified").value(false));
    }

    @Test
    void registerReturnsFieldErrorsAndSkipsService() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "not-an-email", "password": "short", "firstName": " ", "lastName": "",
                                 "phoneNumber": "0812345678"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists())
                .andExpect(jsonPath("$.errors.firstName").exists())
                .andExpect(jsonPath("$.errors.lastName").exists())
                .andExpect(jsonPath("$.errors.phoneNumber").value("must be a valid Kenyan phone number"));

        verify(authService, never()).register(any());
    }

    @Test
    void registerRejectsMalformedJson() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());

        verify(authService, never()).register(any());
    }

    @Test
    void registerReturnsConflictFromService() throws Exception {
        when(authService.register(any(RegisterRequest.class)))
                .thenThrow(new EmailAlreadyRegisteredException());

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(VALID_REGISTER_BODY))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Email is already registered"));
    }

    @Test
    void registerReturnsConflictForDuplicatePhoneNumber() throws Exception {
        when(authService.register(any(RegisterRequest.class))).thenThrow(new PhoneNumberAlreadyRegisteredException());

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(VALID_REGISTER_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Phone number is already registered"));
    }

    @Test
    void registerReturnsConflictWhenDatabaseRejectsDuplicate() throws Exception {
        when(authService.register(any(RegisterRequest.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry for key 'uk_users_email'"));

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(VALID_REGISTER_BODY))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Request conflicts with existing data"));
    }

    @Test
    void registerRejectsFieldsOverMaxLength() throws Exception {
        String longEmail = "a".repeat(250) + "@example.com";
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "%s", "firstName": "%s", "lastName": "%s"}
                                """.formatted(longEmail, "p".repeat(73), "J".repeat(101), "D".repeat(101))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists())
                .andExpect(jsonPath("$.errors.firstName").exists())
                .andExpect(jsonPath("$.errors.lastName").exists());

        verify(authService, never()).register(any());
    }

    @Test
    void registerAcceptsFieldsAtMaxLength() throws Exception {
        when(authService.register(any(RegisterRequest.class))).thenReturn(new UserResponse(
                1L, "jane@example.com", "J", "D", null,
                Set.of(Role.TENANT), UserStatus.ACTIVE, false, LocalDateTime.of(2026, 12, 14, 10, 0)));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "jane@example.com", "password": "%s", "firstName": "%s", "lastName": "%s"}
                                """.formatted("p".repeat(72), "J".repeat(100), "D".repeat(100))))
                .andExpect(status().isCreated());
    }

    @Test
    void loginReturnsToken() throws Exception {
        when(authService.login(any(LoginRequest.class))).thenReturn(new AuthTokens(new LoginResponse("token", "Bearer", 900), "refresh"));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(VALID_LOGIN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("token"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        startsWith("refresh_token=refresh;"),
                        containsString("Path=/api/auth"),
                        containsString("Max-Age=604800"),
                        containsString("HttpOnly"),
                        containsString("SameSite=Strict"),
                        not(containsString("Secure")))));
    }

    @Test
    void loginReturnsFieldErrorsForBlankFields() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "", "password": ""}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());

        verify(authService, never()).login(any());
    }

    @Test
    void loginReturnsUnauthorizedFromService() throws Exception {
        when(authService.login(any(LoginRequest.class)))
                .thenThrow(new InvalidCredentialsException());

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(VALID_LOGIN_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    @Test
    void loginReturnsForbiddenFromService() throws Exception {
        when(authService.login(any(LoginRequest.class)))
                .thenThrow(new AccountSuspendedException());

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(VALID_LOGIN_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Account is suspended"));
    }

    @Test
    void refreshReturnsNewTokensAndRotatedCookie() throws Exception {
        when(authService.refresh("old")).thenReturn(new AuthTokens(new LoginResponse("token", "Bearer", 900), "new"));

        mockMvc.perform(post("/api/auth/refresh").cookie(new Cookie("refresh_token", "old")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("token"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, startsWith("refresh_token=new;")));

        verify(jwtDecoder, never()).decode(any());
    }

    @Test
    void refreshWithoutCookieReturnsUnauthorized() throws Exception {
        when(authService.refresh(null)).thenThrow(new InvalidRefreshTokenException());

        mockMvc.perform(post("/api/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Invalid or expired refresh token"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void logoutClearsCookie() throws Exception {
        mockMvc.perform(post("/api/auth/logout").cookie(new Cookie("refresh_token", "old")))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        startsWith("refresh_token=;"),
                        containsString("Path=/api/auth"),
                        containsString("Max-Age=0"),
                        containsString("HttpOnly"))));

        verify(authService).logout("old");
        verify(jwtDecoder, never()).decode(any());
    }

    @Test
    void meReturnsSignedInUser() throws Exception {
        when(authService.currentUser(42L)).thenReturn(new UserResponse(
                42L, "jane@example.com", "Jane", "Doe", null,
                Set.of(Role.TENANT), UserStatus.ACTIVE, true, LocalDateTime.of(2026, 12, 14, 10, 0)));

        mockMvc.perform(get("/api/auth/me").with(jwt().jwt(token -> token.subject("42"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.emailVerified").value(true));
    }

    @Test
    void meRequiresSignIn() throws Exception {
        mockMvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());

        verify(authService, never()).currentUser(any());
    }

    @Test
    void frontendOriginMayCallApiWithCookies() throws Exception {
        mockMvc.perform(options("/api/auth/login")
                        .header(HttpHeaders.ORIGIN, "http://localhost:4200")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
    }

    @Test
    void otherOriginsMayNotCallApi() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_LOGIN_BODY))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));

        verify(authService, never()).login(any());
    }

    @Test
    void authEndpointsDoNotRequireToken() throws Exception {
        when(authService.login(any(LoginRequest.class))).thenReturn(new AuthTokens(new LoginResponse("token", "Bearer", 900), "refresh"));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(VALID_LOGIN_BODY))
                .andExpect(status().isOk());

        verify(jwtDecoder, never()).decode(any());
    }

    @Test
    void protectedEndpointWithoutTokenReturnsJsonUnauthorized() throws Exception {
        mockMvc.perform(get("/api/anything"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Authentication is required"));
    }

    @Test
    void protectedEndpointWithInvalidTokenReturnsJsonUnauthorized() throws Exception {
        when(jwtDecoder.decode("bad-token")).thenThrow(new BadJwtException("Malformed token"));

        mockMvc.perform(get("/api/anything").header("Authorization", "Bearer bad-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid or expired token"));
    }

    @Test
    void protectedEndpointWithValidTokenPassesSecurity() throws Exception {
        when(jwtDecoder.decode("good-token")).thenReturn(Jwt.withTokenValue("good-token")
                .header("alg", "RS256")
                .subject("1")
                .claim("roles", List.of("TENANT"))
                .build());

        mockMvc.perform(get("/api/anything").header("Authorization", "Bearer good-token"))
                .andExpect(status().isNotFound());
    }

    @Test
    void updateProfileUsesSignedInUser() throws Exception {
        when(authService.updateProfile(42L, new UpdateProfileRequest("Janet", "Doe", "0712345678")))
                .thenReturn(new UserResponse(42L, "jane@example.com", "Janet", "Doe", "+254712345678",
                        Set.of(Role.TENANT), UserStatus.ACTIVE, true, LocalDateTime.of(2026, 12, 16, 10, 0)));

        mockMvc.perform(put("/api/auth/me").with(jwt().jwt(token -> token.subject("42")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName": "Janet", "lastName": "Doe", "phoneNumber": "0712345678"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Janet"));
    }

    @Test
    void updateProfileReturnsFieldErrors() throws Exception {
        mockMvc.perform(put("/api/auth/me").with(jwt().jwt(token -> token.subject("42")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName": " ", "phoneNumber": "123"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.firstName").exists())
                .andExpect(jsonPath("$.errors.lastName").exists())
                .andExpect(jsonPath("$.errors.phoneNumber").exists());

        verify(authService, never()).updateProfile(any(), any());
    }

    @Test
    void changePasswordUsesSignedInUserAndReturnsNewTokens() throws Exception {
        when(authService.changePassword(42L, new ChangePasswordRequest("secret123", "new-secret123")))
                .thenReturn(new AuthTokens(new LoginResponse("new-access", "Bearer", 900), "new-refresh"));

        mockMvc.perform(post("/api/auth/change-password").with(jwt().jwt(token -> token.subject("42")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword": "secret123", "newPassword": "new-secret123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("new-access"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, startsWith("refresh_token=new-refresh")));
    }

    @Test
    void changePasswordReturnsFieldErrors() throws Exception {
        mockMvc.perform(post("/api/auth/change-password").with(jwt().jwt(token -> token.subject("42")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword": "", "newPassword": "short"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.currentPassword").exists())
                .andExpect(jsonPath("$.errors.newPassword").exists());

        verify(authService, never()).changePassword(any(), any());
    }

    @Test
    void changePasswordReturnsBadRequestForWrongCurrentPassword() throws Exception {
        when(authService.changePassword(any(), any())).thenThrow(new IncorrectPasswordException());

        mockMvc.perform(post("/api/auth/change-password").with(jwt().jwt(token -> token.subject("42")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword": "wrong", "newPassword": "new-secret123"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Password is incorrect"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void deleteAccountUsesSignedInUserAndClearsCookie() throws Exception {
        mockMvc.perform(post("/api/auth/delete-account").with(jwt().jwt(token -> token.subject("42")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\": \"secret123\"}"))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        verify(authService).deleteAccount(42L, "secret123");
    }

    @Test
    void deleteAccountRejectsBlankPassword() throws Exception {
        mockMvc.perform(post("/api/auth/delete-account").with(jwt().jwt(token -> token.subject("42")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").exists());

        verify(authService, never()).deleteAccount(any(), any());
    }

    @Test
    void profileEndpointsRequireSignIn() throws Exception {
        mockMvc.perform(put("/api/auth/me").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/change-password").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/delete-account").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }
}
