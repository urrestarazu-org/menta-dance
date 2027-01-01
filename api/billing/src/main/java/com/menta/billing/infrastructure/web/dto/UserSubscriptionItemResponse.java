package com.menta.billing.infrastructure.web.dto;

import com.menta.billing.application.dto.UserSubscriptionEntry;
import java.time.Instant;

/**
 * One entry of the {@code 200} body for {@code GET /api/v1/admin/billing/subscriptions?userId=}
 * (US-BILLING-012, #371).
 *
 * <p>Same fields as the own-history item, plus {@code planName} and {@code cancellable}; the id is
 * named {@code subscriptionId} like the other admin subscription responses. Structurally carries no
 * payment data and no grant or cancellation reason.</p>
 */
public record UserSubscriptionItemResponse(
    String subscriptionId, String planId, String planName, String type, String status,
    Instant startDate, Instant endDate, boolean cancellable
) {

    /** Maps one entry to the wire shape, rendering the type and the status by enum name. */
    public static UserSubscriptionItemResponse from(UserSubscriptionEntry entry) {
        return new UserSubscriptionItemResponse(
            entry.subscriptionId(), entry.planId(), entry.planName(), entry.type().name(), entry.status().name(),
            entry.startDate(), entry.endDate(), entry.cancellable()
        );
    }
}
