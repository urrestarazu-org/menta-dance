package com.menta.bff.application.usecase;

/**
 * Use case that starts the bank transfer payment of a subscription plan (#362). The Billing API owns
 * every decision: it opens the subscription pending verification and verifies the transfer later.
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface SubscribeByBankTransferUseCase {

    /**
     * Starts the transfer payment. Repeating the same idempotency key returns the original payment.
     *
     * @param accessToken    caller's access token
     * @param planId         plan to subscribe to
     * @param idempotencyKey key of the plans page form; the transfer uses a key derived from it, so the
     *                       same form never replays an online checkout as a transfer or the reverse
     * @return where to transfer, the amount, the reference and the plan name
     * @throws com.menta.bff.application.port.out.SubscriptionApiClient.SubscriptionFailureException
     *         on a documented business failure
     */
    SubscriptionTransferView start(String accessToken, String planId, String idempotencyKey);
}
