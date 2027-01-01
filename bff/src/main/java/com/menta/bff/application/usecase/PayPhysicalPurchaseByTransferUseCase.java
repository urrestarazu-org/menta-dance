package com.menta.bff.application.usecase;

/**
 * Use case that starts the bank transfer payment of a quote. Its proof goes through the shared
 * {@link SubmitPaymentProofUseCase}. The Billing API owns every decision, including when the payment
 * is accredited.
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface PayPhysicalPurchaseByTransferUseCase {

    /**
     * Starts the transfer payment. Repeating the same idempotency key returns the original payment.
     *
     * @param accessToken    caller's access token
     * @param quoteId        quote to pay
     * @param idempotencyKey key identifying this attempt, 1 to 128 characters
     * @return where to transfer, the amount and the reference
     */
    BankTransferInstructionsView start(String accessToken, String quoteId, String idempotencyKey);
}
