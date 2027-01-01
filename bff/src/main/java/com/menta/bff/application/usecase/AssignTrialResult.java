package com.menta.bff.application.usecase;

/**
 * What came of an administrator's attempt to grant a trial subscription (#371). A failed attempt is a result, not
 * an exception, so the screen can answer each outcome in its own words.
 *
 * @param outcome  how the attempt ended
 * @param endLabel the trial's last day in Spanish, in the academy's zone; only for {@link Outcome#ASSIGNED}
 */
public record AssignTrialResult(Outcome outcome, String endLabel) {

    /** How the attempt ended. */
    public enum Outcome {
        /** The trial was granted. */
        ASSIGNED,
        /** The account does not exist, or the id is not one. */
        USER_NOT_FOUND,
        /** The plan does not exist, is not active, or the id is not one. */
        PLAN_NOT_AVAILABLE,
        /** The duration is outside 1 to {@link AssignTrialSubscriptionUseCase#MAX_TRIAL_DAYS}, here or at the API. */
        DURATION_OUT_OF_RANGE,
        /** The account already has a pending or active subscription. */
        ALREADY_ACTIVE,
        /** Another operation changed the account's subscription at the same time. */
        CONFLICT,
        /** The reason or another field was refused, before or by the API. */
        INVALID,
        /** The API could not be reached or answered something unusable. */
        UNAVAILABLE
    }

    static AssignTrialResult assigned(String endLabel) {
        return new AssignTrialResult(Outcome.ASSIGNED, endLabel);
    }

    static AssignTrialResult of(Outcome outcome) {
        return new AssignTrialResult(outcome, null);
    }
}
