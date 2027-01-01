package com.menta.bff.application.dto;

import java.time.Instant;

/**
 * One subscription of an account as {@code GET /api/v1/admin/billing/subscriptions?userId=} reports it to an
 * administrator (#371). It carries no payment data and no reason: the API never sends them.
 *
 * @param id          subscription identifier
 * @param planId      plan the subscription belongs to
 * @param planName    name of the plan, {@code null} only when the plan no longer exists
 * @param type        whether it was paid for or granted as a trial
 * @param status      where the subscription stands
 * @param startDate   instant on which it started, {@code null} while it is still pending payment
 * @param endDate     instant on which it ends or ended, {@code null} while it is still pending payment
 * @param cancellable whether the API accepts cancelling it (only an active one)
 */
public record UserSubscription(
        String id,
        String planId,
        String planName,
        SubscriptionHistoryEntry.Type type,
        SubscriptionHistoryEntry.Status status,
        Instant startDate,
        Instant endDate,
        boolean cancellable) {
}
