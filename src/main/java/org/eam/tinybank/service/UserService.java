package org.eam.tinybank.service;

import java.util.Optional;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.eam.tinybank.api.ApiResponse;
import org.eam.tinybank.api.CreateUserRequest;
import org.eam.tinybank.api.EditUserRequest;
import org.eam.tinybank.domain.UserEntity;
import org.eam.tinybank.repository.UserRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Encapsulates validation and conversion logic for user management operations, and calls data access layer.
 */
@Component
@AllArgsConstructor
@Slf4j
public class UserService {

    private final UserRepository userRepository;

    /**
     * Checks if request is valid, and stores new user record. If user email exists, returns a specific message.
     */
    public ApiResponse created(@NonNull CreateUserRequest request) {
        log.info("Creating new user: email={}", request.email());

        return invalid(request)
            .orElseGet(() -> created(UserEntity.from(request)));
    }

    /**
     * Marks the user as inactive, so account operations that start after this call are declined. Operations that are
     * already running are not stopped: they checked the user before, and may still finish after this call returns.
     * Account operations read the user without a lock, so deactivation does not wait for them. It is acceptable,
     * because such an operation started before deactivation.
     */
    @Transactional
    public ApiResponse deactivated(@NonNull String email) {
        return userRepository.findById(email)
            .map(u -> userRepository.save(u.deactivated()))
            .map(u -> ApiResponse.deactivated())
            .orElseGet(() -> ApiResponse.userNotFound(email));
    }

    /**
     * Changes first and last name of the user, and keeps the status, so a deactivated user stays inactive. If another
     * request changed the user after it was read here, the commit fails because of {@link UserEntity#getVersion()}, and
     * {@code GlobalExceptionHandler} returns a conflict.
     */
    @Transactional
    public ApiResponse edited(@NonNull EditUserRequest request) {
        log.info("Editing user: email={}", request.email());

        return userRepository.findById(request.email())
            .map(u -> userRepository.save(u.edited(request)))
            .map(u -> ApiResponse.edited())
            .orElseGet(() -> ApiResponse.userNotFound(request.email()));
    }

    /**
     * The call is idempotent, so no transaction is needed.
     */
    private ApiResponse created(UserEntity userEntity) {
        if (userRepository.existsById(userEntity.getEmail())) {
            return ApiResponse.userExists();
        } else {
            userRepository.save(userEntity);
            return ApiResponse.userCreated();
        }
    }

    private static Optional<ApiResponse> invalid(CreateUserRequest request) {
        return request.validEmail() ? Optional.empty() : Optional.of(ApiResponse.invalidEmail(request.email()));
    }

}