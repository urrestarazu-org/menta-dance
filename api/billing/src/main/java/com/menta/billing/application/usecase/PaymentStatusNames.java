package com.menta.billing.application.usecase;

import com.menta.billing.domain.model.PaymentStatus;

/** The {@code status_type} vocabulary the API publishes for a {@link PaymentStatus}. */
final class PaymentStatusNames {

    private PaymentStatusNames() {
    }

    static String of(PaymentStatus status) {
        return switch (status) {
            case PaymentStatus.AwaitingProvider ignored -> "AWAITING_PROVIDER";
            case PaymentStatus.AwaitingManualVerification ignored -> "AWAITING_MANUAL_VERIFICATION";
            case PaymentStatus.ReconciliationRequired ignored -> "RECONCILIATION_REQUIRED";
            case PaymentStatus.Completed ignored -> "COMPLETED";
            case PaymentStatus.Rejected ignored -> "REJECTED";
            case PaymentStatus.Cancelled ignored -> "CANCELLED";
            case PaymentStatus.Expired ignored -> "EXPIRED";
        };
    }
}
