package com.menta.bff.application.usecase;

import java.time.Instant;

/**
 * A purchase in exception as the administrator's list shows it, already worded in Spanish.
 *
 * @param purchaseId    purchase identifier, for the link to its page
 * @param studentLabel  the buyer's name, or the first characters of the id when the account could not be resolved
 * @param studentEmail  the buyer's email, or {@code null} when the account could not be resolved
 * @param studentUserId the buyer's id for the link to the account, or {@code null} when it could not be resolved:
 *                      there is no link then, so it never leads to a page that does not exist
 * @param modalityLabel what the purchase buys, in Spanish
 * @param amountLabel   amount and currency, es-AR formatted
 * @param createdAt     instant on which the payment was created, for the machine-readable date
 * @param createdLabel  creation date and time in the academy's zone
 * @param sessionCount  sessions left without attendance
 * @param statusLabel   fixed: the list only holds purchases in exception
 */
public record ExceptionPurchaseView(
        String purchaseId, String studentLabel, String studentEmail, String studentUserId, String modalityLabel,
        String amountLabel, Instant createdAt, String createdLabel, int sessionCount, String statusLabel) {

    /** Whether the buyer's account is known, so the name can link to it. */
    public boolean studentLinkable() {
        return studentUserId != null;
    }
}
