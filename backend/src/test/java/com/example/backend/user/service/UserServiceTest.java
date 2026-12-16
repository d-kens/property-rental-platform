package com.example.backend.user.service;

import com.example.backend.auth.exception.PhoneNumberAlreadyRegisteredException;
import com.example.backend.auth.repository.RefreshTokenRepository;
import com.example.backend.user.dto.UpdateUserRequest;
import com.example.backend.user.dto.UserResponse;
import com.example.backend.user.entity.Role;
import com.example.backend.user.entity.User;
import com.example.backend.user.entity.UserStatus;
import com.example.backend.user.exception.OwnAdminAccountException;
import com.example.backend.user.exception.UserNotFoundException;
import com.example.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final Long ADMIN_ID = 1L;
    private static final Long JANE_ID = 2L;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @InjectMocks
    private UserService userService;

    @Test
    void getRejectsUnknownUser() {
        when(userRepository.findById(JANE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.get(JANE_ID)).isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void updateChangesDetailsAndKeepsSessionsOfActiveUser() {
        when(userRepository.findById(JANE_ID)).thenReturn(Optional.of(jane()));

        UserResponse response = userService.update(ADMIN_ID, JANE_ID, new UpdateUserRequest(
                " Janet ", " Smith ", "0712345678", Set.of(Role.TENANT, Role.LANDLORD), UserStatus.ACTIVE));

        assertThat(response.firstName()).isEqualTo("Janet");
        assertThat(response.lastName()).isEqualTo("Smith");
        assertThat(response.phoneNumber()).isEqualTo("+254712345678");
        assertThat(response.roles()).containsExactlyInAnyOrder(Role.TENANT, Role.LANDLORD);
        verifyNoInteractions(refreshTokenRepository);
    }

    @Test
    void suspendingRevokesSessions() {
        User jane = jane();
        when(userRepository.findById(JANE_ID)).thenReturn(Optional.of(jane));

        userService.update(ADMIN_ID, JANE_ID, request(Role.TENANT, UserStatus.SUSPENDED));

        assertThat(jane.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        verify(refreshTokenRepository).revokeAllByUserId(eq(JANE_ID), any());
    }

    @Test
    void updateRejectsTakenPhoneNumber() {
        when(userRepository.findById(JANE_ID)).thenReturn(Optional.of(jane()));
        when(userRepository.existsByPhoneNumber("+254712345678")).thenReturn(true);

        assertThatThrownBy(() -> userService.update(ADMIN_ID, JANE_ID, new UpdateUserRequest(
                "Jane", "Doe", "0712345678", Set.of(Role.TENANT), UserStatus.ACTIVE)))
                .isInstanceOf(PhoneNumberAlreadyRegisteredException.class);
    }

    @Test
    void updateRejectsUnknownUser() {
        when(userRepository.findById(JANE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.update(
                ADMIN_ID, JANE_ID, request(Role.TENANT, UserStatus.ACTIVE)))
                .isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void adminCannotSuspendThemselves() {
        assertThatThrownBy(() -> userService.update(
                ADMIN_ID, ADMIN_ID, request(Role.ADMIN, UserStatus.SUSPENDED)))
                .isInstanceOf(OwnAdminAccountException.class);
    }

    @Test
    void adminCannotRemoveOwnAdminRole() {
        assertThatThrownBy(() -> userService.update(
                ADMIN_ID, ADMIN_ID, request(Role.TENANT, UserStatus.ACTIVE)))
                .isInstanceOf(OwnAdminAccountException.class);
    }

    @Test
    void deleteRemovesUser() {
        User jane = jane();
        when(userRepository.findById(JANE_ID)).thenReturn(Optional.of(jane));

        userService.delete(ADMIN_ID, JANE_ID);

        verify(userRepository).delete(jane);
    }

    @Test
    void adminCannotDeleteThemselves() {
        assertThatThrownBy(() -> userService.delete(ADMIN_ID, ADMIN_ID))
                .isInstanceOf(OwnAdminAccountException.class);
        verify(userRepository, never()).delete(any(User.class));
    }

    private UpdateUserRequest request(Role role, UserStatus status) {
        return new UpdateUserRequest("Jane", "Doe", null, Set.of(role), status);
    }

    private User jane() {
        User user = new User();
        user.setId(JANE_ID);
        user.setEmail("jane@example.com");
        user.setFirstName("Jane");
        user.setLastName("Doe");
        user.setRoles(Set.of(Role.TENANT));
        return user;
    }
}
