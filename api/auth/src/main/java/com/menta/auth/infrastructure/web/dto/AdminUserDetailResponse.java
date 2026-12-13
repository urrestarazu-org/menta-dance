package com.menta.auth.infrastructure.web.dto;

import com.menta.auth.application.dto.AdminUserDetail;
import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.UserStatus;
import java.time.Instant;
import java.util.List;

/**
 * One account as {@code GET /api/v1/admin/users/{userId}} shows it: the fields of a list row plus
 * {@code mustSetPassword} and the latest changes. Never carries the password hash, the token version, tokens or ids
 * of other users.
 */
public record AdminUserDetailResponse(
    String id,
    String email,
    String firstName,
    String lastName,
    Role role,
    UserStatus status,
    boolean demo,
    boolean mustSetPassword,
    Instant createdAt,
    List<AdminUserHistoryEntryResponse> history
) {

    /** Copies the detail as the HTTP representation. */
    public static AdminUserDetailResponse from(AdminUserDetail detail) {
        return new AdminUserDetailResponse(
            detail.id(), detail.email(), detail.firstName(), detail.lastName(), detail.role(), detail.status(),
            detail.demo(), detail.mustSetPassword(), detail.createdAt(),
            detail.history().stream().map(AdminUserHistoryEntryResponse::from).toList()
        );
    }
}
