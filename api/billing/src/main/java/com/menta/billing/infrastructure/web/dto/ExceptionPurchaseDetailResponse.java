package com.menta.billing.infrastructure.web.dto;

import com.menta.billing.application.dto.ExceptionPurchaseDetail;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * {@code 200} body for {@code GET /api/v1/admin/billing/purchases/{purchaseId}} (#924): what an administrator
 * needs to decide how to close a purchase in {@code EXCEPTION}. No sensitive payment data: the merchant account,
 * the external reference and the proof itself are never part of it; {@code hasProof} only says one was submitted
 * (the proof is read through the payment's own endpoints). Unresolvable fields are {@code null}. The reason of the
 * exception is not part of it because the purchase does not store it.
 */
public record ExceptionPurchaseDetailResponse(
    UUID purchaseId, UUID paymentId, UUID userId, String buyerName, String buyerEmail, String targetModality,
    String targetReference, String purchaseType, String courseId, String itemName, BigDecimal amount,
    String currency, String paymentMethod, String paymentStatus, Instant paymentStatusChangedAt,
    String providerPaymentId, Instant createdAt, boolean hasProof, List<SessionResponse> sessions
) {

    /** One class left without attendance. */
    public record SessionResponse(String sessionId, String courseId, String courseName, Instant scheduledAt) {
    }

    /** Maps the application detail to the wire shape. */
    public static ExceptionPurchaseDetailResponse from(ExceptionPurchaseDetail detail) {
        return new ExceptionPurchaseDetailResponse(
            detail.purchaseId(), detail.paymentId(), detail.userId(), detail.buyerName(), detail.buyerEmail(),
            detail.targetModality(), detail.targetReference(), detail.purchaseType(), detail.courseId(),
            detail.itemName(), detail.amount(), detail.currency(), detail.paymentMethod(), detail.paymentStatus(),
            detail.paymentStatusChangedAt(), detail.providerPaymentId(), detail.createdAt(), detail.hasProof(),
            detail.sessions().stream()
                .map(s -> new SessionResponse(s.sessionId(), s.courseId(), s.courseName(), s.scheduledAt()))
                .toList()
        );
    }
}
