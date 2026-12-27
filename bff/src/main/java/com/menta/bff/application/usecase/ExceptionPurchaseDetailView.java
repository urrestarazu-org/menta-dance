package com.menta.bff.application.usecase;

import java.time.Instant;
import java.util.List;

/**
 * A purchase in exception as its resolution page shows it, already worded in Spanish (#924).
 *
 * @param purchaseId      purchase identifier, for the resolution form
 * @param studentLabel    the buyer's name, or the first characters of the id when the account could not be resolved
 * @param studentEmail    the buyer's email, or {@code null}
 * @param studentUserId   the buyer's id for the link to the account, or {@code null} when it could not be resolved
 * @param modalityLabel   what the purchase buys, in Spanish
 * @param purchaseType    {@code Mensual}, {@code Clase individual} or {@code Sin dato}
 * @param itemLabel       course or plan bought, or {@code Sin dato}
 * @param amountLabel     amount and currency, es-AR formatted
 * @param createdAt       instant on which the payment was created, for the machine-readable date
 * @param createdLabel    creation date and time in the academy's zone
 * @param paymentId       payment identifier, for the link to the payment and its proof
 * @param methodLabel     payment method, in Spanish
 * @param statusLabel     where the payment stands, in Spanish
 * @param statusChangedAt when that last changed, or {@code null}
 * @param statusChangedLabel that moment in the academy's zone, or {@code null}
 * @param providerLabel   the provider's payment id, or {@code Sin asignar}
 * @param hasProof        whether a transfer proof was submitted
 * @param reasonLabel     the reason of the exception, which the API does not keep: says so
 * @param sessions        classes left without attendance
 */
public record ExceptionPurchaseDetailView(
        String purchaseId, String studentLabel, String studentEmail, String studentUserId, String modalityLabel,
        String purchaseType, String itemLabel, String amountLabel, Instant createdAt, String createdLabel,
        String paymentId, String methodLabel, String statusLabel, Instant statusChangedAt,
        String statusChangedLabel, String providerLabel, boolean hasProof, String reasonLabel,
        List<SessionView> sessions) {

    /**
     * One class left without attendance.
     *
     * @param courseLabel course title, or {@code Sin dato}
     * @param startsAt    start of the class in UTC, or {@code null}
     * @param startsLabel start in the academy's zone, or {@code Sin dato}
     */
    public record SessionView(String courseLabel, Instant startsAt, String startsLabel) {
    }

    /** Whether the buyer's account is known, so the name can link to it. */
    public boolean studentLinkable() {
        return studentUserId != null;
    }

    /** Whether there are classes to list. */
    public boolean hasSessions() {
        return !sessions.isEmpty();
    }
}
