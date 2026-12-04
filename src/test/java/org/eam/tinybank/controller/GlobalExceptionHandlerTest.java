package org.eam.tinybank.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.eam.tinybank.api.ApiResponse;
import org.eam.tinybank.domain.UserEntity;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

class GlobalExceptionHandlerTest {

    /**
     * Checks that a failed version check returns 409 CONFLICT, so the client knows it can repeat the request.
     */
    @Test
    void shouldReturnConflictForOptimisticLockingFailure() {
        var response = new GlobalExceptionHandler()
            .conflict(new ObjectOptimisticLockingFailureException(UserEntity.class, "user@test.com"));

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals(ApiResponse.conflict(), response.getBody());
    }

}