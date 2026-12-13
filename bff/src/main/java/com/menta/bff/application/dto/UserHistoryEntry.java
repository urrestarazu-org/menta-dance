package com.menta.bff.application.dto;

import java.time.Instant;

/**
 * One administrative change of an account, as {@code AdminUserHistoryEntry} in {@code auth-v1.yaml} names it.
 *
 * @param action        what happened, e.g. {@code ROLE_CHANGED}; the API may add new ones
 * @param previousValue value before the change, or {@code null}
 * @param newValue      value after the change, or {@code null}
 * @param actorEmail    email of the administrator who made it, or {@code null} when that account no longer exists
 * @param occurredAt    when it happened (UTC upstream)
 */
public record UserHistoryEntry(
        String action, String previousValue, String newValue, String actorEmail, Instant occurredAt) {
}
