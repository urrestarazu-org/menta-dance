package com.menta.billing.application.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One row of the admin EXCEPTION-purchases inbox (#237, design C5). {@code physicalSessionIds}
 * is {@code []}, never {@code null}, for a zero-session {@code EXCEPTION} row (D7) — this read
 * path never rehydrates a {@code Purchase}, so no domain invariant is exercised here.
 *
 * <p>{@code buyerName} and {@code buyerEmail} (#924) are filled by {@code ListExceptionPurchasesUseCaseImpl}
 * from the identity of the buyer, and are {@code null} when the account cannot be resolved.</p>
 */
public record ExceptionPurchaseItem(
    UUID purchaseId, UUID paymentId, UUID userId, String targetModality, String targetReference,
    BigDecimal amount, String currency, Instant createdAt, List<String> physicalSessionIds,
    String buyerName, String buyerEmail
) {

    /** A row as the repository reads it, with its buyer still unresolved. */
    public ExceptionPurchaseItem(
        UUID purchaseId, UUID paymentId, UUID userId, String targetModality, String targetReference,
        BigDecimal amount, String currency, Instant createdAt, List<String> physicalSessionIds
    ) {
        this(purchaseId, paymentId, userId, targetModality, targetReference, amount, currency, createdAt,
            physicalSessionIds, null, null);
    }

    /** The same row with its buyer. */
    public ExceptionPurchaseItem withBuyer(String name, String email) {
        return new ExceptionPurchaseItem(purchaseId, paymentId, userId, targetModality, targetReference, amount,
            currency, createdAt, physicalSessionIds, name, email);
    }
}
