package com.menta.auth.infrastructure.web.dto;

import com.menta.auth.application.dto.AdminUserHistoryEntry;
import java.time.Instant;

/** One change of the account history, as {@code GET /api/v1/admin/users/{userId}} shows it. */
public record AdminUserHistoryEntryResponse(
    String action, String previousValue, String newValue, String actorEmail, Instant occurredAt
) {

    /** Copies the entry as the HTTP representation. */
    public static AdminUserHistoryEntryResponse from(AdminUserHistoryEntry entry) {
        return new AdminUserHistoryEntryResponse(
            entry.action(), entry.previousValue(), entry.newValue(), entry.actorEmail(), entry.occurredAt()
        );
    }
}
