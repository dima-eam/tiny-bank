package org.eam.tinybank.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eam.tinybank.api.CreateUserRequest;
import org.eam.tinybank.api.EditUserRequest;
import org.junit.jupiter.api.Test;

class UserEntityTest {

    @Test
    void shouldKeepUserDataWhenDeactivated() {
        var user = UserEntity.from(new CreateUserRequest("first", "last", "user@test.com"));
        assertFalse(user.inactive());

        var deactivated = user.deactivated();
        assertTrue(deactivated.inactive());
        assertEquals("user@test.com", deactivated.getEmail());
        assertEquals("first", deactivated.getFirstname());
        assertEquals("last", deactivated.getLastname());
    }

    @Test
    void shouldKeepEmailAndStatusWhenEdited() {
        var user = UserEntity.from(new CreateUserRequest("first", "last", "user@test.com")).deactivated();

        var edited = user.edited(new EditUserRequest("new", "name", "user@test.com"));
        assertTrue(edited.inactive());
        assertEquals("user@test.com", edited.getEmail());
        assertEquals("new", edited.getFirstname());
        assertEquals("name", edited.getLastname());
    }

}
