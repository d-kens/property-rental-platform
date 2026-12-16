package com.example.backend.user.controller;

import com.example.backend.config.ActiveAdminAuthorizationManager;
import com.example.backend.config.SecurityConfig;
import com.example.backend.config.SecurityErrorHandler;
import com.example.backend.user.dto.UpdateUserRequest;
import com.example.backend.user.dto.UserResponse;
import com.example.backend.user.entity.Role;
import com.example.backend.user.entity.User;
import com.example.backend.user.entity.UserStatus;
import com.example.backend.user.exception.OwnAdminAccountException;
import com.example.backend.user.exception.UserNotFoundException;
import com.example.backend.user.repository.UserRepository;
import com.example.backend.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class, ActiveAdminAuthorizationManager.class})
class UserControllerTest {

    private static final UserResponse JANE = new UserResponse(
            2L, "jane@example.com", "Jane", "Doe", null,
            Set.of(Role.TENANT), UserStatus.ACTIVE, true, LocalDateTime.of(2026, 12, 16, 10, 0));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void createAdmin() {
        User admin = new User();
        admin.setId(1L);
        admin.setRoles(Set.of(Role.ADMIN));
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
    }

    @Test
    void listReturnsUsersWithPageDetails() throws Exception {
        when(userService.list(0, 20)).thenReturn(new PageImpl<>(List.of(JANE), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/users").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].email").value("jane@example.com"))
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void listRejectsInvalidPaging() throws Exception {
        mockMvc.perform(get("/api/users?size=101").with(admin())).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/users?size=0").with(admin())).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/users?page=-1").with(admin())).andExpect(status().isBadRequest());

        verifyNoInteractions(userService);
    }

    @Test
    void getReturnsNotFoundForUnknownUser() throws Exception {
        when(userService.get(99L)).thenThrow(new UserNotFoundException());

        mockMvc.perform(get("/api/users/99").with(admin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("User not found"));
    }

    @Test
    void updatePassesSignedInAdminAndRequest() throws Exception {
        UpdateUserRequest request = new UpdateUserRequest(
                "Jane", "Doe", null, Set.of(Role.TENANT), UserStatus.ACTIVE);
        when(userService.update(1L, 2L, request)).thenReturn(JANE);

        mockMvc.perform(put("/api/users/2").with(admin()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"firstName": "Jane", "lastName": "Doe", "roles": ["TENANT"], "status": "ACTIVE"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2));
    }

    @Test
    void updateReturnsFieldErrors() throws Exception {
        mockMvc.perform(put("/api/users/2").with(admin()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"firstName": " ", "lastName": "", "phoneNumber": "123", "roles": []}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.firstName").exists())
                .andExpect(jsonPath("$.errors.lastName").exists())
                .andExpect(jsonPath("$.errors.phoneNumber").exists())
                .andExpect(jsonPath("$.errors.roles").exists())
                .andExpect(jsonPath("$.errors.status").exists());

        verifyNoInteractions(userService);
    }

    @Test
    void updateRejectsUnknownRole() throws Exception {
        mockMvc.perform(put("/api/users/2").with(admin()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"firstName": "Jane", "lastName": "Doe", "roles": ["OWNER"], "status": "ACTIVE"}
                        """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(userService);
    }

    @Test
    void deleteReturnsNoContent() throws Exception {
        mockMvc.perform(delete("/api/users/2").with(admin())).andExpect(status().isNoContent());

        verify(userService).delete(1L, 2L);
    }

    @Test
    void deletingOwnAdminAccountReturnsConflict() throws Exception {
        doThrow(new OwnAdminAccountException()).when(userService).delete(1L, 1L);

        mockMvc.perform(delete("/api/users/1").with(admin())).andExpect(status().isConflict());
    }

    private JwtRequestPostProcessor admin() {
        return jwt().jwt(token -> token.subject("1"));
    }
}
