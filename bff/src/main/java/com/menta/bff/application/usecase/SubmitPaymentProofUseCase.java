package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.PaymentProofFile;

/**
 * Use case that uploads the proof of a bank transfer, whatever started it: a physical class
 * purchase (#553) or a subscription (#362). The proof only leaves the payment waiting for
 * verification; the Billing API verifies it and decides.
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface SubmitPaymentProofUseCase {

    /**
     * Forwards the proof; the file is never kept by the BFF.
     *
     * @param accessToken caller's access token
     * @param paymentId   transfer payment the proof belongs to
     * @param proof       the file chosen by the student
     * @throws com.menta.bff.application.port.out.PaymentApiClient.PaymentFailureException if the file is
     *         rejected or the upload budget is spent
     * @throws com.menta.bff.application.port.out.BillingApiClient.NotFoundException if the payment is
     *         unknown, foreign or no longer awaits a proof
     */
    void execute(String accessToken, String paymentId, PaymentProofFile proof);
}
