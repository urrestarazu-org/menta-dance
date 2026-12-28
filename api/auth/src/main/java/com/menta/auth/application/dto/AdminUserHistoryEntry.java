package com.menta.auth.application.dto;

import java.time.Instant;

/**
 * One change of the account history an administrator sees. It names the actor by email only: ids of other users
 * are never exposed.
 *
 * @param action what happened, e.g. {@code ROLE_CHANGED} or {@code PASSWORD_RESET_ISSUED}
 * @param previousValue the value before the change, or {@code null}
 * @param newValue the value after the change, or {@code null}; never a token
 * @param actorEmail the email of the administrator who made the change, or {@code null} when that account no
 *     longer exists
 * @param occurredAt when the change happened
 */
public record AdminUserHistoryEntry(
    String action, String previousValue, String newValue, String actorEmail, Instant occurredAt
) {
}
