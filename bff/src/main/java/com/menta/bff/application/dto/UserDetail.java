package com.menta.bff.application.dto;

import java.time.Instant;
import java.util.List;

/**
 * One account as {@code GET /api/v1/admin/users/{userId}} returns it ({@code AdminUserDetail} in
 * {@code auth-v1.yaml}).
 *
 * @param firstName       first name, {@code null} for accounts without a profile
 * @param lastName        last name, {@code null} for accounts without a profile
 * @param demo            whether it is a demo account
 * @param mustSetPassword whether an administrator created it and its owner has not chosen a password yet
 * @param createdAt       sign-up moment (UTC upstream)
 * @param history         latest changes, newest first
 */
public record UserDetail(
        String id,
        String email,
        String firstName,
        String lastName,
        UserRole role,
        UserStatus status,
        boolean demo,
        boolean mustSetPassword,
        Instant createdAt,
        List<UserHistoryEntry> history) {

    /** Copies the history so the detail cannot change after it is built. */
    public UserDetail {
        history = List.copyOf(history);
    }
}
