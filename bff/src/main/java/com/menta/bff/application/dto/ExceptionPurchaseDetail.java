package com.menta.bff.application.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * The detail of one purchase in {@code EXCEPTION} ({@code ExceptionPurchaseDetailResponse} in
 * {@code billing-v1.yaml}, #924): what the administrator needs to decide how to close it. Whatever the API could
 * not resolve is {@code null}. The API does not store the reason of the exception, so there is none here.
 *
 * @param purchaseId             purchase identifier
 * @param paymentId              identifier of the payment that funded it
 * @param userId                 identifier of the buyer
 * @param buyerName              how the buyer is shown, or {@code null}
 * @param buyerEmail             the buyer's email, or {@code null}
 * @param targetModality         whether it buys a physical course or a virtual plan
 * @param purchaseType           {@code MONTHLY} or {@code INDIVIDUAL} for a physical purchase, or {@code null}
 * @param itemName               title of the course or name of the plan bought, or {@code null}
 * @param amount                 amount paid
 * @param currency               ISO 4217 currency code of the amount
 * @param paymentMethod          {@code MERCADO_PAGO} or {@code BANK_TRANSFER}, as the API says it
 * @param paymentStatus          where the payment stands
 * @param paymentStatusChangedAt when that last changed, or {@code null} while the payment is not final
 * @param providerPaymentId      the provider's id of the payment, or {@code null} while there is none
 * @param createdAt              instant on which the payment was created, in UTC
 * @param hasProof               whether a transfer proof was submitted
 * @param sessions               classes the exception left without attendance; empty when it had none
 */
public record ExceptionPurchaseDetail(
        String purchaseId,
        String paymentId,
        String userId,
        String buyerName,
        String buyerEmail,
        PaymentModality targetModality,
        String purchaseType,
        String itemName,
        BigDecimal amount,
        String currency,
        String paymentMethod,
        PaymentStatusType paymentStatus,
        Instant paymentStatusChangedAt,
        String providerPaymentId,
        Instant createdAt,
        boolean hasProof,
        List<AffectedSession> sessions) {

    /**
     * One class left without attendance.
     *
     * @param sessionId   identifier of the session
     * @param courseName  title of its course, or {@code null}
     * @param scheduledAt start of the class in UTC, or {@code null}
     */
    public record AffectedSession(String sessionId, String courseName, Instant scheduledAt) {
    }
}
