package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.PasswordResetKind;

/**
 * What came of an administrator's attempt to let an account owner choose a new password. A failed attempt is a
 * result, not an exception, so the screen can answer each outcome in its own words.
 *
 * @param outcome      how the attempt ended
 * @param kind         which link was issued; only for {@link Outcome#EMAIL_SENT} and {@link Outcome#LINK_ISSUED}
 * @param link         the single-use link; only for {@link Outcome#LINK_ISSUED}. It is a credential:
 *                     {@link #toString()} never prints it
 * @param expiresLabel when the link stops working, worded in the academy's zone; only for the issued outcomes
 * @param email        email of the account as the list showed it, or {@code null} when it was not a usable email
 */
public record IssuePasswordResetResult(
        Outcome outcome, PasswordResetKind kind, String link, String expiresLabel, String email) {

    /** How the attempt ended. */
    public enum Outcome {
        /** The API queued the email to the account's own address. */
        EMAIL_SENT,
        /** The API returned the single-use link, to be shown once. */
        LINK_ISSUED,
        /** The account does not exist. */
        USER_NOT_FOUND,
        /** The account is a demo account. */
        DEMO,
        /** The account is inactive, suspended or locked. */
        NOT_ELIGIBLE,
        /** The data was refused, before or by the API. */
        INVALID,
        /** The API could not be reached or answered something unusable. */
        UNAVAILABLE
    }

    static IssuePasswordResetResult of(Outcome outcome) {
        return new IssuePasswordResetResult(outcome, null, null, null, null);
    }

    /** Deliberately omits the link. */
    @Override
    public String toString() {
        return "IssuePasswordResetResult[outcome=" + outcome + ", kind=" + kind + "]";
    }
}
