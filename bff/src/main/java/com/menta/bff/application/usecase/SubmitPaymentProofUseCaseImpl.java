package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.PaymentProofFile;
import com.menta.bff.application.port.out.PaymentApiClient;
import lombok.RequiredArgsConstructor;

/** Implementation of {@link SubmitPaymentProofUseCase}: the Billing API validates type, size and content. */
@RequiredArgsConstructor
public class SubmitPaymentProofUseCaseImpl implements SubmitPaymentProofUseCase {

    private final PaymentApiClient paymentApiClient;

    @Override
    public void execute(String accessToken, String paymentId, PaymentProofFile proof) {
        paymentApiClient.submitPaymentProof(accessToken, paymentId, proof);
    }
}
