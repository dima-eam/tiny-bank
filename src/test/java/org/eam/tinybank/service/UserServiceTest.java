package org.eam.tinybank.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;
import org.apache.commons.lang3.RandomStringUtils;
import org.eam.tinybank.AbstractPostgresTest;
import org.eam.tinybank.api.ApiResponse;
import org.eam.tinybank.api.CreateUserRequest;
import org.eam.tinybank.api.EditUserRequest;
import org.eam.tinybank.domain.UserEntity;
import org.eam.tinybank.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Tests user changes on PostgreSQL, including the version check that stops two requests from overwriting each other.
 */
class UserServiceTest extends AbstractPostgresTest {

    @Autowired
    private UserService userService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TransactionTemplate transactionTemplate;

    /**
     * Checks that edit changes the names, keeps the status, and increments the version.
     */
    @Test
    void shouldEditUser() {
        var email = createUser();

        assertEquals(ApiResponse.edited(), userService.edited(new EditUserRequest("new", "name", email)));

        var user = user(email);
        assertEquals("new", user.getFirstname());
        assertEquals("name", user.getLastname());
        assertFalse(user.inactive());
        assertEquals(1L, user.getVersion());
    }

    /**
     * Checks that edit keeps a deactivated user inactive.
     */
    @Test
    void shouldEditDeactivatedUser() {
        var email = createUser();
        userService.deactivated(email);

        assertEquals(ApiResponse.edited(), userService.edited(new EditUserRequest("new", "name", email)));

        assertTrue(user(email).inactive());
    }

    @Test
    void shouldNotEditMissingUser() {
        var email = "missing@test.com";

        assertEquals(ApiResponse.userNotFound(email), userService.edited(new EditUserRequest("new", "name", email)));
    }

    /**
     * Checks that an edit fails if the user was deactivated after the edit read the user. Without the version, the edit
     * would save the old active status, and the user would be active again. The repeated edit reads the user again, so
     * it succeeds and keeps the user inactive.
     */
    @Test
    void shouldFailEditWhenUserDeactivatedAfterRead() {
        var email = createUser();

        assertThrows(OptimisticLockingFailureException.class, () ->
            changeWithAnotherChangeAfterRead(email,
                                             u -> u.edited(new EditUserRequest("new", "name", email)),
                                             () -> userService.deactivated(email)));

        var user = user(email);
        assertTrue(user.inactive());
        assertEquals("test", user.getFirstname());

        // The client repeats the request after 409 CONFLICT
        assertEquals(ApiResponse.edited(), userService.edited(new EditUserRequest("new", "name", email)));
        user = user(email);
        assertEquals("new", user.getFirstname());
        assertTrue(user.inactive());
    }

    /**
     * Checks that a deactivation fails if the user was edited after the deactivation read the user. Without the
     * version, the deactivation would save the old names. The repeated deactivation reads the user again, so it
     * succeeds and keeps the new names.
     */
    @Test
    void shouldFailDeactivationWhenUserEditedAfterRead() {
        var email = createUser();

        assertThrows(OptimisticLockingFailureException.class, () -> changeWithAnotherChangeAfterRead(
            email,
            UserEntity::deactivated,
            () -> userService.edited(new EditUserRequest("new", "name", email))));

        var user = user(email);
        assertFalse(user.inactive());
        assertEquals("new", user.getFirstname());

        // The client repeats the request after 409 CONFLICT
        assertEquals(ApiResponse.deactivated(), userService.deactivated(email));
        user = user(email);
        assertTrue(user.inactive());
        assertEquals("new", user.getFirstname());
    }

    /**
     * Does the same as the service methods: reads the user and saves the change in one transaction. Between the read
     * and the save, another request changes the user in its own transaction and commits. It runs in another thread,
     * otherwise it would join this transaction.
     */
    private void changeWithAnotherChangeAfterRead(String email,
                                                  UnaryOperator<UserEntity> change,
                                                  Runnable anotherChange) {
        transactionTemplate.executeWithoutResult(s -> {
            var user = user(email);
            CompletableFuture.runAsync(anotherChange).join();
            userRepository.save(change.apply(user));
        });
    }

    private String createUser() {
        var email = RandomStringUtils.insecure().nextAlphabetic(10) + "@test.com";
        userService.created(new CreateUserRequest("test", "test", email));

        return email;
    }

    private UserEntity user(String email) {
        return userRepository.findById(email).orElseThrow();
    }

}