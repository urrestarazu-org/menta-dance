package com.menta.bff.application.usecase;

/**
 * Use case that cancels a subscription of an account on the administrator's behalf (#371). Different from
 * {@link CancelSubscriptionUseCase}, the student's own cancellation.
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface CancelUserSubscriptionUseCase {

    /**
     * Cancels the subscription, only when it is an active subscription of that account.
     *
     * @param accessToken    caller's access token
     * @param userId         identifier of the account, as it came in the path
     * @param subscriptionId identifier of the subscription, as it came in the path
     * @param reason         why it is cancelled, as submitted; never logged
     * @return how the attempt ended
     */
    CancelUserSubscriptionResult execute(String accessToken, String userId, String subscriptionId, String reason);
}
