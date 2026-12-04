package org.eam.tinybank.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import org.eam.tinybank.api.CreateUserRequest;
import org.eam.tinybank.api.EditUserRequest;

/**
 * Represents a user profile registered in the system.
 */
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Getter
@EqualsAndHashCode
public class UserEntity {

    @Id
    @NonNull
    private String email;
    @NonNull
    private String firstname;
    @NonNull
    private String lastname;
    @Enumerated(EnumType.STRING)
    @NonNull
    private Status status;
    /**
     * Hibernate increments the version on every update, and the update fails if the version in the database is not the
     * one that was read. So two requests that change the same user do not overwrite each other: e.g. an edit can not
     * write back the old status of a user who was deactivated after the edit read the user. The request that fails
     * can be repeated. User data changes rarely, so this is cheaper than locking the user row on every read.
     * <p>
     * Null for a new user, so Spring Data inserts it instead of merging. The copy methods below must keep the version,
     * otherwise the check does not work.
     */
    @Version
    private Long version;

    /**
     * Creates a user record from given request, and active status.
     */
    public static UserEntity from(@NonNull CreateUserRequest request) {
        return new UserEntity(request.email(), request.firstname(), request.lastname(), Status.ACTIVATED, null);
    }

    /**
     * Creates a <b>new</b> instance with same data but inactive.
     */
    public UserEntity deactivated() {
        return new UserEntity(email, firstname, lastname, Status.DEACTIVATED, version);
    }

    /**
     * Creates a <b>new</b> instance with first and last name from the request, and same status.
     */
    public UserEntity edited(@NonNull EditUserRequest request) {
        return new UserEntity(email, request.firstname(), request.lastname(), status, version);
    }

    public boolean inactive() {
        return status == Status.DEACTIVATED;
    }

    public enum Status {
        ACTIVATED, DEACTIVATED
    }

}