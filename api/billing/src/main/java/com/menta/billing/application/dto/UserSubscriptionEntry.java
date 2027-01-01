package com.menta.billing.application.dto;

import com.menta.billing.domain.model.SubscriptionStatus;
import com.menta.billing.domain.model.SubscriptionType;
import java.time.Instant;

/**
 * One subscription of a user as an admin sees it (US-BILLING-012, #371): the {@link
 * SubscriptionHistoryEntry} projection plus the plan's name and whether it can be cancelled.
 *
 * <p>Carries nothing from the payment side (no payment id, no provider preference or checkout
 * URL) and neither the grant nor the cancellation reason — the same criterion as the own-history
 * route, so a listing can never leak what the admin wrote about a subscription.</p>
 *
 * <p>{@code planName} is {@code null} only when the plan row no longer resolves.</p>
 *
 * <p>{@code cancellable} mirrors what {@code CancelSubscriptionUseCaseImpl} accepts on the admin
 * route: only an {@code ACTIVE} subscription; every other status answers {@code 404}.</p>
 */
public record UserSubscriptionEntry(
    String subscriptionId, String planId, String planName, SubscriptionType type, SubscriptionStatus status,
    Instant startDate, Instant endDate, boolean cancellable
) {

    /** Enriches one history row with the resolved plan name. */
    public static UserSubscriptionEntry of(SubscriptionHistoryEntry entry, String planName) {
        return new UserSubscriptionEntry(
            entry.id(), entry.planId(), planName, entry.type(), entry.status(), entry.startDate(), entry.endDate(),
            entry.status() == SubscriptionStatus.ACTIVE
        );
    }
}
