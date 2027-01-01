package com.menta.billing.application.usecase;

import com.menta.billing.application.dto.SubscriptionHistoryEntry;
import com.menta.billing.application.dto.UserSubscriptionEntry;
import com.menta.billing.application.port.in.ListUserSubscriptionsUseCase;
import com.menta.billing.application.port.out.PlanRepository;
import com.menta.billing.application.port.out.SubscriptionRepository;
import com.menta.billing.domain.exception.UserNotFoundException;
import com.menta.billing.domain.model.Plan;
import com.menta.billing.domain.model.PlanId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;

/**
 * Default {@link ListUserSubscriptionsUseCase} (US-BILLING-012, #371).
 *
 * <p>Reuses the own-history read ({@link SubscriptionRepository#findHistoryByUserId(UUID)}), which
 * already returns the projection and the order, and only adds the plan name. Plans resolve through
 * {@link PlanRepository#findById(PlanId)}, whatever their status, because a subscription sold on a
 * plan that was deactivated later must still show its name — and once per distinct plan, not per
 * row.</p>
 *
 * <p>No {@code Transactional*} decorator, matching {@link GetSubscriptionHistoryUseCaseImpl}: only
 * reads, each covered by the adapter's own {@code readOnly} transaction.</p>
 */
@RequiredArgsConstructor
public class ListUserSubscriptionsUseCaseImpl implements ListUserSubscriptionsUseCase {

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;

    @Override
    public List<UserSubscriptionEntry> list(UUID userId, boolean isAdmin) {
        if (!isAdmin) {
            throw new UserNotFoundException();
        }
        List<SubscriptionHistoryEntry> history = subscriptionRepository.findHistoryByUserId(userId);
        Map<String, Optional<String>> planNames = new HashMap<>();
        return history.stream()
            .map(entry -> UserSubscriptionEntry.of(
                entry, planNames.computeIfAbsent(entry.planId(), this::planName).orElse(null)
            ))
            .toList();
    }

    /** Empty, and cached as such, when the plan no longer resolves. */
    private Optional<String> planName(String planId) {
        return planRepository.findById(PlanId.of(planId)).map(Plan::getName);
    }
}
