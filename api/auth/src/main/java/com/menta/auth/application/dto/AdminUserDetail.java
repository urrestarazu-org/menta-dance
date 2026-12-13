package com.menta.auth.application.dto;

import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.UserStatus;
import java.time.Instant;
import java.util.List;

/**
 * What an administrator sees of one account on its detail page: what a list row has, whether its holder still has
 * to choose a password, and its latest administrative changes. Credentials, the token version and tokens are
 * deliberately not part of it.
 *
 * @param firstName {@code null} for accounts without profile
 * @param lastName {@code null} for accounts without profile
 * @param mustSetPassword whether an administrator created the account and its holder has not chosen a password yet
 * @param history the latest changes, newest first, at most {@link #HISTORY_LIMIT}
 */
public record AdminUserDetail(
    String id,
    String email,
    String firstName,
    String lastName,
    Role role,
    UserStatus status,
    boolean demo,
    boolean mustSetPassword,
    Instant createdAt,
    List<AdminUserHistoryEntry> history
) {

    /** How many history entries the detail carries. */
    public static final int HISTORY_LIMIT = 20;

    /** Copies the history so the detail cannot change after it is built. */
    public AdminUserDetail {
        history = List.copyOf(history);
    }
}
