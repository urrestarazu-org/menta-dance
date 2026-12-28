package com.menta.auth.application.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * One row of the audit trail of a user, as stored.
 *
 * @param actorId the administrator who made the change; internal, never shown as such
 * @param action what happened, e.g. {@code ROLE_CHANGED}
 * @param previousValue the value before the change, or {@code null}
 * @param newValue the value after the change, or {@code null}
 * @param occurredAt when the change happened
 */
public record UserAuditEntry(
    UUID actorId, String action, String previousValue, String newValue, Instant occurredAt
) {
}
