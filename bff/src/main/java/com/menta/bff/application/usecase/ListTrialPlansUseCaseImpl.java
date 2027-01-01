package com.menta.bff.application.usecase;

import com.menta.bff.application.port.out.BillingApiClient;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of {@link ListTrialPlansUseCase} (#371). The plans are those of the public catalog
 * ({@code GET /api/v1/billing/plans}, only active ones), the same the plans page shows: the API accepts a trial only
 * on an active plan. A failure is logged by its class only.
 */
@Slf4j
@RequiredArgsConstructor
public class ListTrialPlansUseCaseImpl implements ListTrialPlansUseCase {

    private final BillingApiClient billingApiClient;

    @Override
    public TrialPlansView execute() {
        try {
            return new TrialPlansView(billingApiClient.getPlans().stream()
                    .map(plan -> new TrialPlansView.Plan(plan.id(), plan.name())).toList(), false);
        } catch (BillingApiClient.NotFoundException | BillingApiClient.ServiceUnavailableException e) {
            log.warn("Plan catalog unavailable for the trial form: {}", e.getClass().getSimpleName());
            return new TrialPlansView(List.of(), true);
        }
    }
}
