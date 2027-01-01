package com.menta.bff.application.usecase;

import com.menta.bff.application.port.out.PhysicalPurchaseApiClient;
import lombok.RequiredArgsConstructor;

/** Implementation of {@link PayPhysicalPurchaseByTransferUseCase}: it words the amount, nothing else. */
@RequiredArgsConstructor
public class PayPhysicalPurchaseByTransferUseCaseImpl implements PayPhysicalPurchaseByTransferUseCase {

    private final PhysicalPurchaseApiClient purchaseApiClient;

    @Override
    public BankTransferInstructionsView start(String accessToken, String quoteId, String idempotencyKey) {
        return BankTransferInstructionsView.of(
                purchaseApiClient.createBankTransferCheckout(accessToken, quoteId, idempotencyKey));
    }
}
