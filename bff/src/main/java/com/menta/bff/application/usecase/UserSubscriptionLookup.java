package com.menta.bff.application.usecase;

/**
 * One subscription of an account, looked up for the cancellation page (#371), or why it cannot be shown there.
 *
 * @param outcome how the lookup ended
 * @param row     the subscription; only for {@link Outcome#FOUND}
 */
public record UserSubscriptionLookup(Outcome outcome, UserSubscriptionsView.Row row) {

    /** How the lookup ended. */
    public enum Outcome {
        /** The subscription belongs to the account and can be cancelled. */
        FOUND,
        /** The account has no subscription with that id, or an id is not a UUID. */
        NOT_FOUND,
        /** The subscription belongs to the account but is not active any more. */
        NOT_CANCELLABLE,
        /** The Billing API could not be read. */
        UNAVAILABLE
    }

    static UserSubscriptionLookup of(Outcome outcome) {
        return new UserSubscriptionLookup(outcome, null);
    }
}
