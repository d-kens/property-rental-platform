package com.example.backend.user;

import com.example.backend.TestcontainersConfiguration;
import com.example.backend.auth.repository.RefreshTokenRepository;
import com.example.backend.auth.service.TokenService;
import com.example.backend.user.entity.Role;
import com.example.backend.user.entity.User;
import com.example.backend.user.entity.UserStatus;
import com.example.backend.user.repository.UserRepository;
import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.http.Cookie;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class UserManagementIntegrationTest {

    private static final String PASSWORD_BODY = "{\"password\": \"secret123\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private User admin;
    private User jane;
    private String adminToken;
    private String janeToken;

    @BeforeEach
    void createUsers() {
        userRepository.deleteAll();
        admin = save("admin@example.com", Role.ADMIN);
        jane = save("jane@example.com", Role.TENANT);
        adminToken = tokenService.generateAccessToken(admin);
        janeToken = tokenService.generateAccessToken(jane);
    }

    @Test
    void requestsWithoutTokenAreUnauthorized() throws Exception {
        for (ResultActions result : callEveryAdminEndpoint(null)) {
            result.andExpect(status().isUnauthorized());
        }
    }

    @Test
    void tenantsAndLandlordsAreForbidden() throws Exception {
        String landlordToken = tokenService.generateAccessToken(save("landlord@example.com", Role.LANDLORD));

        for (String token : new String[]{janeToken, landlordToken}) {
            for (ResultActions result : callEveryAdminEndpoint(token)) {
                result.andExpect(status().isForbidden());
            }
        }
        assertThat(userRepository.existsById(jane.getId())).isTrue();
    }

    @Test
    void demotedAdminIsForbiddenAndCannotPromoteThemselvesAgain() throws Exception {
        admin.setRoles(Set.of(Role.TENANT));
        userRepository.save(admin);

        for (ResultActions result : callEveryAdminEndpoint(adminToken)) {
            result.andExpect(status().isForbidden());
        }
        update(adminToken, admin.getId(), "ADMIN", "ACTIVE").andExpect(status().isForbidden());
        assertThat(reload(admin).getRoles()).containsExactly(Role.TENANT);
    }

    @Test
    void suspendedAdminIsForbiddenAndCannotLiftSuspension() throws Exception {
        admin.setStatus(UserStatus.SUSPENDED);
        userRepository.save(admin);

        for (ResultActions result : callEveryAdminEndpoint(adminToken)) {
            result.andExpect(status().isForbidden());
        }
        update(adminToken, admin.getId(), "ADMIN", "ACTIVE").andExpect(status().isForbidden());
        assertThat(reload(admin).getStatus()).isEqualTo(UserStatus.SUSPENDED);
    }

    @Test
    void deletedAdminIsForbidden() throws Exception {
        userRepository.delete(admin);

        for (ResultActions result : callEveryAdminEndpoint(adminToken)) {
            result.andExpect(status().isForbidden());
        }
    }

    @Test
    void listReturnsNewestFirstWithoutPasswordHashes() throws Exception {
        call(HttpMethod.GET, "/api/users?page=0&size=1", adminToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].email").value("jane@example.com"))
                .andExpect(jsonPath("$.content[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.page.totalPages").value(2));
    }

    @Test
    void listLoadsRolesInOneBatch() throws Exception {
        for (int i = 0; i < 10; i++) {
            save("tenant" + i + "@example.com", Role.TENANT);
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        call(HttpMethod.GET, "/api/users", adminToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(12));

        long statements = statistics.getPrepareStatementCount();
        statistics.setStatisticsEnabled(false);
        assertThat(statements).isLessThanOrEqualTo(4);
    }

    @Test
    void adminGetsOneUser() throws Exception {
        call(HttpMethod.GET, "/api/users/" + jane.getId(), adminToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(jane.getId()))
                .andExpect(jsonPath("$.email").value("jane@example.com"))
                .andExpect(jsonPath("$.roles[0]").value("TENANT"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void profileEditDoesNotUndoSuspensionMadeAtTheSameTime() {
        TransactionTemplate profileEdit = new TransactionTemplate(transactionManager);
        TransactionTemplate suspension = new TransactionTemplate(transactionManager);
        suspension.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        profileEdit.executeWithoutResult(edit -> {
            User editing = userRepository.findById(jane.getId()).orElseThrow();
            suspension.executeWithoutResult(suspend ->
                    userRepository.findById(jane.getId()).orElseThrow().setStatus(UserStatus.SUSPENDED));
            editing.setFirstName("Janet");
        });

        User updated = reload(jane);
        assertThat(updated.getFirstName()).isEqualTo("Janet");
        assertThat(updated.getStatus()).isEqualTo(UserStatus.SUSPENDED);
    }

    @Test
    void adminUpdatesUser() throws Exception {
        call(HttpMethod.PUT, "/api/users/" + jane.getId(), adminToken, """
                {"firstName": "Janet", "lastName": "Smith", "phoneNumber": "0712345678",
                 "roles": ["TENANT", "LANDLORD"], "status": "ACTIVE",
                 "email": "other@example.com", "emailVerified": true}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", containsInAnyOrder("TENANT", "LANDLORD")));

        User updated = reload(jane);
        assertThat(updated.getFirstName()).isEqualTo("Janet");
        assertThat(updated.getPhoneNumber()).isEqualTo("+254712345678");
        assertThat(updated.getRoles()).containsExactlyInAnyOrder(Role.TENANT, Role.LANDLORD);
        assertThat(updated.getEmail()).isEqualTo("jane@example.com");
        assertThat(updated.isEmailVerified()).isFalse();
    }

    @Test
    void suspendingEndsSessionsAndBlocksSignIn() throws Exception {
        Cookie session = login().andExpect(status().isOk()).andReturn().getResponse().getCookie("refresh_token");

        update(adminToken, jane.getId(), "TENANT", "SUSPENDED").andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/refresh").cookie(session)).andExpect(status().isUnauthorized());
        login().andExpect(status().isForbidden());
        call(HttpMethod.PUT, "/api/auth/me", janeToken, "{\"firstName\": \"Janet\", \"lastName\": \"Doe\"}")
                .andExpect(status().isForbidden());
        call(HttpMethod.POST, "/api/auth/delete-account", janeToken, PASSWORD_BODY)
                .andExpect(status().isForbidden());
        assertThat(reload(jane).getFirstName()).isEqualTo("Jane");
    }

    @Test
    void adminCannotLockThemselvesOut() throws Exception {
        update(adminToken, admin.getId(), "ADMIN", "SUSPENDED").andExpect(status().isConflict());
        update(adminToken, admin.getId(), "TENANT", "ACTIVE").andExpect(status().isConflict());
        call(HttpMethod.DELETE, "/api/users/" + admin.getId(), adminToken, null).andExpect(status().isConflict());
        call(HttpMethod.POST, "/api/auth/delete-account", adminToken, PASSWORD_BODY)
                .andExpect(status().isConflict());

        User unchanged = reload(admin);
        assertThat(unchanged.getRoles()).containsExactly(Role.ADMIN);
        assertThat(unchanged.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void adminDeletesUserAndTheirSessions() throws Exception {
        login().andExpect(status().isOk());

        call(HttpMethod.DELETE, "/api/users/" + jane.getId(), adminToken, null).andExpect(status().isNoContent());

        assertThat(userRepository.existsById(jane.getId())).isFalse();
        assertThat(refreshTokenRepository.count()).isZero();
        call(HttpMethod.GET, "/api/users/" + jane.getId(), adminToken, null).andExpect(status().isNotFound());
    }

    @Test
    void userUpdatesOwnDetailsButNotRolesStatusOrEmail() throws Exception {
        call(HttpMethod.PUT, "/api/auth/me", janeToken, """
                {"firstName": "Janet", "lastName": "Smith", "phoneNumber": "0712345678",
                 "roles": ["ADMIN"], "status": "SUSPENDED", "email": "other@example.com"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Janet"));

        User updated = reload(jane);
        assertThat(updated.getLastName()).isEqualTo("Smith");
        assertThat(updated.getPhoneNumber()).isEqualTo("+254712345678");
        assertThat(updated.getRoles()).containsExactly(Role.TENANT);
        assertThat(updated.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(updated.getEmail()).isEqualTo("jane@example.com");
    }

    @Test
    void userCannotTakeAnotherUsersPhoneNumber() throws Exception {
        admin.setPhoneNumber("+254712345678");
        userRepository.save(admin);

        call(HttpMethod.PUT, "/api/auth/me", janeToken,
                "{\"firstName\": \"Jane\", \"lastName\": \"Doe\", \"phoneNumber\": \"0712345678\"}")
                .andExpect(status().isConflict());
    }

    @Test
    void userDeletesOwnAccountAndIsSignedOut() throws Exception {
        login().andExpect(status().isOk());

        call(HttpMethod.POST, "/api/auth/delete-account", janeToken, PASSWORD_BODY)
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("refresh_token", 0));

        assertThat(userRepository.existsById(jane.getId())).isFalse();
        assertThat(userRepository.existsById(admin.getId())).isTrue();
        assertThat(refreshTokenRepository.count()).isZero();
        login().andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordDoesNotDeleteAccount() throws Exception {
        call(HttpMethod.POST, "/api/auth/delete-account", janeToken, "{\"password\": \"wrong-password\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Password is incorrect"));

        assertThat(userRepository.existsById(jane.getId())).isTrue();
    }

    private ResultActions[] callEveryAdminEndpoint(String token) throws Exception {
        String janePath = "/api/users/" + jane.getId();
        return new ResultActions[]{
                call(HttpMethod.GET, "/api/users", token, null),
                call(HttpMethod.GET, janePath, token, null),
                update(token, jane.getId(), "TENANT", "ACTIVE"),
                call(HttpMethod.DELETE, janePath, token, null)
        };
    }

    private ResultActions update(String token, Long id, String role, String status) throws Exception {
        return call(HttpMethod.PUT, "/api/users/" + id, token, """
                {"firstName": "Jane", "lastName": "Doe", "roles": ["%s"], "status": "%s"}
                """.formatted(role, status));
    }

    private ResultActions login() throws Exception {
        return call(HttpMethod.POST, "/api/auth/login", null,
                "{\"email\": \"jane@example.com\", \"password\": \"secret123\"}");
    }

    private ResultActions call(HttpMethod method, String path, String token, String body) throws Exception {
        MockHttpServletRequestBuilder builder = request(method, path);
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(builder);
    }

    private User reload(User user) {
        return userRepository.findById(user.getId()).orElseThrow();
    }

    private User save(String email, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("secret123"));
        user.setFirstName("Jane");
        user.setLastName("Doe");
        user.setRoles(Set.of(role));
        return userRepository.save(user);
    }
}
