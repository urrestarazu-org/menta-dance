package com.menta.bff.application.usecase;

/**
 * Use case that tells the student where one of their payments stands, whatever it pays. The answer
 * is informative only: the BFF never decides a payment.
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface GetPaymentStatusUseCase {

    /**
     * Reads the payment status.
     *
     * @param accessToken caller's access token
     * @param paymentId   payment id as received; anything that is not a UUID is never sent upstream
     * @return the status as text and what it means
     * @throws com.menta.bff.application.port.out.BillingApiClient.NotFoundException if the id is not a
     *         UUID, or the payment does not exist or is not the caller's
     */
    PaymentStatusPageView execute(String accessToken, String paymentId);
}
