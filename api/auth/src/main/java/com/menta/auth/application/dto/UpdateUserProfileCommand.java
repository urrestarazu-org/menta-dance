package com.menta.auth.application.dto;

import java.util.Objects;
import java.util.UUID;

/**
 * Request for an administrator to change the first and last name of a user (#917).
 *
 * <p>The names are validated by the domain ({@code UserProfile} rules). {@link #toString()} never prints them.
 *
 * @param actorId the administrator making the change, recorded in the audit trail
 * @param targetUserId the user whose name changes
 * @param firstName the new given name
 * @param lastName the new family name
 */
public record UpdateUserProfileCommand(UUID actorId, UUID targetUserId, String firstName, String lastName) {

    /**
     * Validates that every component is present.
     *
     * @throws NullPointerException when any component is null
     */
    public UpdateUserProfileCommand {
        Objects.requireNonNull(actorId, "actorId cannot be null");
        Objects.requireNonNull(targetUserId, "targetUserId cannot be null");
        Objects.requireNonNull(firstName, "firstName cannot be null");
        Objects.requireNonNull(lastName, "lastName cannot be null");
    }

    @Override
    public String toString() {
        return "UpdateUserProfileCommand{profile=***}";
    }
}
