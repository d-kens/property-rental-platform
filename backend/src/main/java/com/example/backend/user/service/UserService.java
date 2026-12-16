package com.example.backend.user.service;

import com.example.backend.auth.exception.PhoneNumberAlreadyRegisteredException;
import com.example.backend.auth.repository.RefreshTokenRepository;
import com.example.backend.common.PhoneNumbers;
import com.example.backend.user.dto.UpdateUserRequest;
import com.example.backend.user.dto.UserResponse;
import com.example.backend.user.entity.Role;
import com.example.backend.user.entity.User;
import com.example.backend.user.entity.UserStatus;
import com.example.backend.user.exception.OwnAdminAccountException;
import com.example.backend.user.exception.UserNotFoundException;
import com.example.backend.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;

    @Transactional(readOnly = true)
    public Page<UserResponse> list(int page, int size) {
        PageRequest newestFirst = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"));
        return userRepository.findAll(newestFirst).map(UserResponse::from);
    }

    @Transactional(readOnly = true)
    public UserResponse get(Long userId) {
        return userRepository.findById(userId)
                .map(UserResponse::from)
                .orElseThrow(UserNotFoundException::new);
    }

    @Transactional
    public UserResponse update(Long adminId, Long userId, UpdateUserRequest request) {
        boolean keepsAdminAccess = request.status() == UserStatus.ACTIVE && request.roles().contains(Role.ADMIN);
        if (adminId.equals(userId) && !keepsAdminAccess) {
            throw new OwnAdminAccountException();
        }

        User user = userRepository.findById(userId).orElseThrow(UserNotFoundException::new);

        String phoneNumber = PhoneNumbers.normalize(request.phoneNumber()).orElse(null);
        if (phoneNumber != null && !phoneNumber.equals(user.getPhoneNumber())
                && userRepository.existsByPhoneNumber(phoneNumber)) {
            throw new PhoneNumberAlreadyRegisteredException();
        }

        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        user.setPhoneNumber(phoneNumber);
        user.setRoles(new HashSet<>(request.roles()));
        user.setStatus(request.status());

        if (request.status() == UserStatus.SUSPENDED) {
            refreshTokenRepository.revokeAllByUserId(userId, LocalDateTime.now());
        }
        return UserResponse.from(user);
    }

    @Transactional
    public void delete(Long adminId, Long userId) {
        if (adminId.equals(userId)) {
            throw new OwnAdminAccountException();
        }

        User user = userRepository.findById(userId).orElseThrow(UserNotFoundException::new);
        userRepository.delete(user);
    }
}
