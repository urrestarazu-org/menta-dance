package com.menta.bff.application.usecase;

import java.time.LocalDate;
import java.util.List;

/**
 * The subscriptions of an account worded for the administrator's detail page (#371), or the fact that they could
 * not be read. An unreadable list is never shown as an empty one.
 *
 * @param rows        the subscriptions, newest first; empty when there are none or when they could not be read
 * @param unavailable whether the Billing API could not be read
 */
public record UserSubscriptionsView(List<Row> rows, boolean unavailable) {

    static UserSubscriptionsView unavailableView() {
        return new UserSubscriptionsView(List.of(), true);
    }

    /**
     * Whether the account has a pending or active subscription, so the API would refuse a new trial: the page then
     * explains it instead of offering the button.
     */
    public boolean blocksNewSubscription() {
        return rows.stream().anyMatch(Row::occupiesSlot);
    }

    /**
     * One subscription.
     *
     * @param id          subscription identifier, for the cancellation link
     * @param planName    name of the plan, or a generic label when the plan no longer exists
     * @param typeLabel   «Prueba» or «Paga»
     * @param statusLabel status in Spanish
     * @param tone        weight of the status badge
     * @param startDate   first day, for the machine-readable {@code <time>}; {@code null} while pending payment
     * @param startLabel  first day in Spanish, in the academy's zone
     * @param endDate     last day, for the machine-readable {@code <time>}; {@code null} while pending payment
     * @param endLabel    last day in Spanish, in the academy's zone
     * @param cancellable whether the page offers «Anular» (only an active subscription)
     * @param occupiesSlot whether it is pending or active, which keeps the API from granting another one
     */
    public record Row(
            String id,
            String planName,
            String typeLabel,
            String statusLabel,
            BadgeTone tone,
            LocalDate startDate,
            String startLabel,
            LocalDate endDate,
            String endLabel,
            boolean cancellable,
            boolean occupiesSlot) {
    }
}
