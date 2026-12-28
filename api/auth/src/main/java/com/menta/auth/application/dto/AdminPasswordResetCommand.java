package com.menta.auth.application.dto;

import java.util.Objects;
import java.util.UUID;

/**
 * Request of an administrator to let a user choose a new password.
 *
 * @param actorId the administrator asking, recorded in the audit trail
 * @param targetUserId the user who will choose the password
 * @param delivery how the link reaches the user
 */
public record AdminPasswordResetCommand(UUID actorId, UUID targetUserId, PasswordResetDelivery delivery) {

    /**
     * Validates that every component is present.
     *
     * @throws NullPointerException when any component is null
     */
    public AdminPasswordResetCommand {
        Objects.requireNonNull(actorId, "actorId cannot be null");
        Objects.requireNonNull(targetUserId, "targetUserId cannot be null");
        Objects.requireNonNull(delivery, "delivery cannot be null");
    }
}
