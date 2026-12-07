package org.eam.tinybank.controller;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

import lombok.AllArgsConstructor;
import org.eam.tinybank.api.ApiResponse;
import org.eam.tinybank.api.CreateUserRequest;
import org.eam.tinybank.api.EditUserRequest;
import org.eam.tinybank.service.UserService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Encapsulates endpoints for user operations, such as create, edit and deactivate. NOTE that responses have HTTP status
 * 200 OK or 400 BAD REQUEST, even though 201 CREATED might be useful, and 409 CONFLICT when another request changed
 * the same user at the same time.
 */
@RestController
@RequestMapping("/api/user")
@AllArgsConstructor
class UserController implements RestSupport {

    private final UserService userService;

    @PreAuthorize("hasRole('USER')")
    @PostMapping(path = "create", consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
    ResponseEntity<ApiResponse> create(@RequestBody CreateUserRequest request) {
        return responseFrom(userService.created(request));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping(path = "edit", consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
    ResponseEntity<ApiResponse> edit(@RequestBody EditUserRequest request) {
        return responseFrom(userService.edited(request));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping(path = "deactivate", produces = APPLICATION_JSON_VALUE)
    ResponseEntity<ApiResponse> deactivate(@RequestParam String email) {
        return responseFrom(userService.deactivated(email));
    }

}