package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.BankTransferPayment;
import com.menta.bff.application.dto.PlanSummary;
import com.menta.bff.application.port.out.BillingApiClient;
import com.menta.bff.application.port.out.SubscriptionApiClient;
import lombok.RequiredArgsConstructor;

/**
 * Implementation of {@link SubscribeByBankTransferUseCase}. The plan name comes from the public plans
 * catalog; it is enrichment only, so once the transfer exists a catalog failure never hides its
 * instructions.
 */
@RequiredArgsConstructor
public class SubscribeByBankTransferUseCaseImpl implements SubscribeByBankTransferUseCase {

    /** Same suffix as the class transfer key ({@link PurchaseQuoteView#transferIdempotencyKey()}). */
    private static final String TRANSFER_KEY_SUFFIX = "-transfer";

    private final SubscriptionApiClient subscriptionApiClient;
    private final BillingApiClient billingApiClient;

    @Override
    public SubscriptionTransferView start(String accessToken, String planId, String idempotencyKey) {
        BankTransferPayment transfer = subscriptionApiClient.createBankTransferSubscription(
                accessToken, planId, transferKey(idempotencyKey));
        return new SubscriptionTransferView(BankTransferInstructionsView.of(transfer), planName(planId));
    }

    /** The key of the transfer attempt, derived from the one of the plans page form. */
    static String transferKey(String idempotencyKey) {
        return idempotencyKey + TRANSFER_KEY_SUFFIX;
    }

    private String planName(String planId) {
        try {
            return billingApiClient.getPlans().stream()
                    .filter(plan -> plan.id().equals(planId))
                    .map(PlanSummary::name)
                    .findFirst().orElse(null);
        } catch (BillingApiClient.NotFoundException | BillingApiClient.ServiceUnavailableException e) {
            return null;
        }
    }
}
