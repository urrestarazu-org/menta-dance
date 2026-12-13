package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.UserRole;
import com.menta.bff.application.dto.UserStatus;
import java.time.LocalDate;
import java.util.List;

/**
 * One account worded for the administrator's detail page, or why it could not be shown.
 *
 * @param outcome         whether the account could be read
 * @param id              account identifier, normalized
 * @param email           account email
 * @param displayName     first and last name, or {@code "Sin nombre"}
 * @param firstName       trimmed first name for the edit form, empty when the account has none
 * @param lastName        trimmed last name for the edit form, empty when the account has none
 * @param role            account role
 * @param status          account status
 * @param demo            whether it is a demo account
 * @param mustSetPassword whether its owner has not chosen a password yet
 * @param createdDate     sign-up day, for the machine-readable {@code <time>} attribute
 * @param createdLabel    sign-up day in Spanish, in the academy's zone
 * @param password        which password actions the page offers
 * @param history         latest changes, newest first
 */
public record UserDetailView(
        Outcome outcome,
        String id,
        String email,
        String displayName,
        String firstName,
        String lastName,
        UserRole role,
        UserStatus status,
        boolean demo,
        boolean mustSetPassword,
        LocalDate createdDate,
        String createdLabel,
        PasswordActions password,
        List<UserHistoryRow> history) {

    /** Whether the account could be read. */
    public enum Outcome {
        /** The account was read. */
        FOUND,
        /** The account does not exist, or the id is not one. */
        NOT_FOUND,
        /** The API could not be reached or answered something unusable. */
        UNAVAILABLE
    }

    /**
     * Which password actions the page offers, so the administrator never reaches a refusal: the API decides by the
     * same rules, this only avoids offering what it would refuse.
     */
    public enum PasswordActions {
        /** An active account: a password-reset email or link. */
        PASSWORD_RESET,
        /** An account pending activation: an activation email or link. */
        ACTIVATION,
        /** A demo account: nothing. */
        NONE_DEMO,
        /** An inactive, suspended or locked account: nothing. */
        NONE_STATUS
    }

    static UserDetailView of(Outcome outcome) {
        return new UserDetailView(
                outcome, null, null, null, null, null, null, null, false, false, null, null, null, List.of());
    }

    /** Whether the page offers the two password actions. */
    public boolean passwordActionsAvailable() {
        return password == PasswordActions.PASSWORD_RESET || password == PasswordActions.ACTIVATION;
    }
}
