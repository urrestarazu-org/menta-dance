package com.menta.bff.application.usecase;

/**
 * What came of an administrator's attempt to change the name of an account (#917). A failed attempt is a result,
 * not an exception, so the screen can answer each outcome in its own words.
 *
 * @param outcome     how the attempt ended
 * @param displayName the account's name as it is now, or its email when it has none; only for
 *                    {@link Outcome#UPDATED}
 */
public record UpdateUserProfileResult(Outcome outcome, String displayName) {

    /** How the attempt ended. */
    public enum Outcome {
        /** The account has the name (the API audits a real change; the same name is an idempotent success). */
        UPDATED,
        /** The account does not exist, or the id is not one. */
        USER_NOT_FOUND,
        /** The account is a demo account. */
        DEMO,
        /** The names were refused, before or by the API. */
        INVALID,
        /** The API could not be reached or answered something unusable. */
        UNAVAILABLE
    }

    static UpdateUserProfileResult updated(String displayName) {
        return new UpdateUserProfileResult(Outcome.UPDATED, displayName);
    }

    static UpdateUserProfileResult of(Outcome outcome) {
        return new UpdateUserProfileResult(outcome, null);
    }
}
