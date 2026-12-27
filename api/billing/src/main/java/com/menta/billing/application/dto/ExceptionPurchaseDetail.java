package com.menta.billing.application.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Everything an administrator needs to decide how to close a purchase in {@code EXCEPTION} (#924).
 *
 * <p>Nothing here is sensitive payment data: the merchant account, the external reference and the proof's
 * content never appear, and the proof is only said to exist. Fields that cannot be resolved are {@code null}.
 * The exception's own reason is deliberately absent: the purchase does not store it (it only travels in the
 * {@code billing.PurchaseExceptioned} outbox event).</p>
 *
 * @param buyerName how the buyer is shown, or {@code null} when the account cannot be resolved
 * @param buyerEmail the buyer's email, or {@code null} when the account cannot be resolved
 * @param targetModality {@code PHYSICAL} or {@code VIRTUAL}
 * @param targetReference the quote id (physical) or the plan id (virtual) the payment funds
 * @param purchaseType {@code MONTHLY} or {@code INDIVIDUAL} for a physical purchase whose quote still exists
 * @param courseId the course bought, for a physical purchase whose quote still exists
 * @param itemName the course title or the plan name, when it can be resolved
 * @param paymentMethod {@code MERCADO_PAGO} or {@code BANK_TRANSFER}
 * @param paymentStatus the payment's {@code status_type}, such as {@code COMPLETED}
 * @param paymentStatusChangedAt when that status last changed; {@code null} while the payment is not terminal
 * @param providerPaymentId the provider's payment id, once bound
 * @param hasProof whether a transfer proof was submitted
 * @param sessions the classes the exception left without attendance, in the purchase's order
 */
public record ExceptionPurchaseDetail(
    UUID purchaseId, UUID paymentId, UUID userId, String buyerName, String buyerEmail, String targetModality,
    String targetReference, String purchaseType, String courseId, String itemName, BigDecimal amount,
    String currency, String paymentMethod, String paymentStatus, Instant paymentStatusChangedAt,
    String providerPaymentId, Instant createdAt, boolean hasProof, List<AffectedSession> sessions
) {

    /** One class left without attendance; everything but the id is {@code null} when it cannot be resolved. */
    public record AffectedSession(String sessionId, String courseId, String courseName, Instant scheduledAt) {
    }
}
