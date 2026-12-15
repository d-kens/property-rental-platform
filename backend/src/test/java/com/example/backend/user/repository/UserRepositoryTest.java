package com.example.backend.user.repository;

import com.example.backend.TestcontainersConfiguration;
import com.example.backend.user.entity.Role;
import com.example.backend.user.entity.User;
import com.example.backend.user.entity.UserStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@Import(TestcontainersConfiguration.class)
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @Test
    void savesUserWithRolesAndDefaults() {
        User saved = userRepository.saveAndFlush(user("jane@example.com", "+254712345678", Role.LANDLORD, Role.TENANT));

        User found = userRepository.findById(saved.getId()).orElseThrow();
        assertThat(found.getRoles()).containsExactlyInAnyOrder(Role.LANDLORD, Role.TENANT);
        assertThat(found.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(found.isEmailVerified()).isFalse();
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    void findsUserByEmailIgnoringCase() {
        userRepository.saveAndFlush(user("jane@example.com", null, Role.TENANT));

        assertThat(userRepository.findByEmail("Jane@Example.com")).isPresent();
        assertThat(userRepository.findByEmail("other@example.com")).isEmpty();
    }

    @Test
    void checksIfEmailExists() {
        userRepository.saveAndFlush(user("jane@example.com", null, Role.TENANT));

        assertThat(userRepository.existsByEmail("jane@example.com")).isTrue();
        assertThat(userRepository.existsByEmail("other@example.com")).isFalse();
    }

    @Test
    void checksIfPhoneNumberExists() {
        userRepository.saveAndFlush(user("jane@example.com", "+254712345678", Role.TENANT));

        assertThat(userRepository.existsByPhoneNumber("+254712345678")).isTrue();
        assertThat(userRepository.existsByPhoneNumber("+254799999999")).isFalse();
    }

    @Test
    void rejectsDuplicateEmailWithDifferentCase() {
        userRepository.saveAndFlush(user("jane@example.com", null, Role.TENANT));

        assertThatThrownBy(() -> userRepository.saveAndFlush(user("JANE@example.com", null, Role.LANDLORD)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsDuplicatePhoneNumber() {
        userRepository.saveAndFlush(user("jane@example.com", "+254712345678", Role.TENANT));

        assertThatThrownBy(() -> userRepository.saveAndFlush(user("john@example.com", "+254712345678", Role.TENANT)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private User user(String email, String phoneNumber, Role... roles) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("hashed");
        user.setFirstName("Jane");
        user.setLastName("Doe");
        user.setPhoneNumber(phoneNumber);
        user.setRoles(Set.of(roles));
        return user;
    }
}
