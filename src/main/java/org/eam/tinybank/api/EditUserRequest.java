package org.eam.tinybank.api;

import lombok.NonNull;

/**
 * New first and last name of the user found by email. Email can not be changed, because it identifies the user.
 */
public record EditUserRequest(@NonNull String firstname, @NonNull String lastname, @NonNull String email) {

}