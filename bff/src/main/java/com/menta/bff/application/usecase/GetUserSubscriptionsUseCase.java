package com.menta.bff.application.usecase;

/**
 * Use case that reads the subscriptions of an account for the administrator (#371).
 *
 * <p>Part of Clean Architecture application layer. A failure never throws: it reads as the outcome that names it.
 * </p>
 */
public interface GetUserSubscriptionsUseCase {

    /**
     * Reads every subscription of the account, newest first.
     *
     * @param accessToken caller's access token
     * @param userId      identifier of the account, as it came in the path
     * @return the subscriptions worded for the page; unavailable when the token is missing, the id is not a UUID
     *         or the API cannot be read
     */
    UserSubscriptionsView execute(String accessToken, String userId);

    /**
     * Looks one subscription of the account up, for its cancellation page.
     *
     * @param accessToken    caller's access token
     * @param userId         identifier of the account, as it came in the path
     * @param subscriptionId identifier of the subscription, as it came in the path
     * @return the subscription, or why the page cannot show it
     */
    UserSubscriptionLookup find(String accessToken, String userId, String subscriptionId);
}
