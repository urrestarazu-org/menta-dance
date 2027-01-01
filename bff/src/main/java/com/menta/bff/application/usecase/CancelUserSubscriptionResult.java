package com.menta.bff.application.usecase;

/**
 * What came of an administrator's attempt to cancel a subscription of an account (#371).
 *
 * @param outcome          how the attempt ended
 * @param accessEndsLabel  the last day of access in Spanish, in the academy's zone; only for
 *                         {@link Outcome#CANCELLED}
 */
public record CancelUserSubscriptionResult(Outcome outcome, String accessEndsLabel) {

    /** How the attempt ended. */
    public enum Outcome {
        /** The subscription was cancelled; the access lasts until its end date. */
        CANCELLED,
        /** The account has no active subscription with that id (absent, already cancelled or expired). */
        NOT_CANCELLABLE,
        /** Another operation changed the subscription at the same time. */
        CONFLICT,
        /** The reason was refused, before or by the API. */
        INVALID,
        /** The API could not be reached or answered something unusable. */
        UNAVAILABLE
    }

    static CancelUserSubscriptionResult cancelled(String accessEndsLabel) {
        return new CancelUserSubscriptionResult(Outcome.CANCELLED, accessEndsLabel);
    }

    static CancelUserSubscriptionResult of(Outcome outcome) {
        return new CancelUserSubscriptionResult(outcome, null);
    }
}
