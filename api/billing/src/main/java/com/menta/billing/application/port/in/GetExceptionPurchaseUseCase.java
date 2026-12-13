package com.menta.billing.application.port.in;

import com.menta.billing.application.dto.ExceptionPurchaseDetail;
import java.util.UUID;

/** The detail of one purchase in {@code EXCEPTION}, read-only. */
public interface GetExceptionPurchaseUseCase {

    /**
     * Reads the purchase with its buyer, what it bought, its payment and the classes it left without attendance.
     *
     * @throws com.menta.billing.domain.exception.PurchaseNotFoundException when it does not exist or is not in
     *     {@code EXCEPTION} any more
     */
    ExceptionPurchaseDetail get(UUID purchaseId);
}
