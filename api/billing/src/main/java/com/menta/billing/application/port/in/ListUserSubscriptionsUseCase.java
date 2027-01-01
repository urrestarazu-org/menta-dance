package com.menta.billing.application.port.in;

import com.menta.billing.application.dto.UserSubscriptionEntry;
import java.util.List;
import java.util.UUID;

/**
 * Application-layer entry point for an admin reading another user's subscriptions (US-BILLING-012,
 * #371), so a subscription can be picked for cancellation.
 */
public interface ListUserSubscriptionsUseCase {

    /**
     * Every subscription of the user, in any status, newest created first. An empty list, never an
     * exception, when the user has none.
     *
     * <p>Billing does not own users, so an unknown {@code userId} also answers an empty list: this
     * read has no existence check (the trial grant is the write that verifies the target user).</p>
     *
     * @throws com.menta.billing.domain.exception.UserNotFoundException if the caller is not an
     *     admin — defense in depth behind the route's own role gate, same shape as the trial grant
     */
    List<UserSubscriptionEntry> list(UUID userId, boolean isAdmin);
}
