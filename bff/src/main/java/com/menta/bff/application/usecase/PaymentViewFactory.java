package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.ExceptionPurchase;
import com.menta.bff.application.dto.ExceptionPurchaseDetail;
import com.menta.bff.application.dto.PaymentModality;
import com.menta.bff.application.dto.PaymentStatusType;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;

/** Words a payment for the administrator's screens: the formatting lives here, not in controller or template. */
@RequiredArgsConstructor
final class PaymentViewFactory {

    private static final Locale AR = Locale.forLanguageTag("es-AR");
    private static final DateTimeFormatter MOMENT_FORMAT =
            DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy, HH:mm", AR);
    private static final DateTimeFormatter CLASS_FORMAT =
            DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy, HH:mm", AR);
    private static final String NO_DATA = "Sin dato";
    private static final String NO_PROVIDER_ID = "Sin asignar";
    private static final String REASON_NOT_KEPT = "El sistema todavía no registra el motivo de la excepción.";
    private static final int SHORT_ID_LENGTH = 8;

    private final ZoneId displayZone;

    PaymentVerificationView of(String paymentId, String userId, PaymentModality modality, BigDecimal amount,
            String currency, PaymentStatusType status, boolean hasProof, Instant createdAt) {
        return new PaymentVerificationView(paymentId, shortId(userId), amount(amount, currency), createdAt,
                MOMENT_FORMAT.format(createdAt.atZone(displayZone)), "Transferencia", modality(modality), status,
                status(status), hasProof);
    }

    ExceptionPurchaseView of(ExceptionPurchase purchase) {
        boolean known = purchase.buyerName() != null && !purchase.buyerName().isBlank();
        return new ExceptionPurchaseView(purchase.purchaseId(), studentLabel(purchase.buyerName(), purchase.userId()),
                known ? blankToNull(purchase.buyerEmail()) : null, known ? purchase.userId() : null,
                modality(purchase.targetModality()), amount(purchase.amount(), purchase.currency()),
                purchase.createdAt(), MOMENT_FORMAT.format(purchase.createdAt().atZone(displayZone)),
                purchase.physicalSessionIds().size(), "En excepción");
    }

    ExceptionPurchaseDetailView of(ExceptionPurchaseDetail purchase) {
        boolean known = purchase.buyerName() != null && !purchase.buyerName().isBlank();
        List<ExceptionPurchaseDetailView.SessionView> sessions = purchase.sessions().stream()
                .map(session -> new ExceptionPurchaseDetailView.SessionView(
                        orNoData(session.courseName()), session.scheduledAt(),
                        session.scheduledAt() == null ? NO_DATA
                                : CLASS_FORMAT.format(session.scheduledAt().atZone(displayZone))))
                .toList();
        return new ExceptionPurchaseDetailView(purchase.purchaseId(),
                studentLabel(purchase.buyerName(), purchase.userId()),
                known ? blankToNull(purchase.buyerEmail()) : null, known ? purchase.userId() : null,
                modality(purchase.targetModality()), purchaseType(purchase.purchaseType()),
                orNoData(purchase.itemName()), amount(purchase.amount(), purchase.currency()), purchase.createdAt(),
                MOMENT_FORMAT.format(purchase.createdAt().atZone(displayZone)), purchase.paymentId(),
                method(purchase.paymentMethod()), status(purchase.paymentStatus()), purchase.paymentStatusChangedAt(),
                purchase.paymentStatusChangedAt() == null ? null
                        : MOMENT_FORMAT.format(purchase.paymentStatusChangedAt().atZone(displayZone)),
                purchase.providerPaymentId() == null || purchase.providerPaymentId().isBlank() ? NO_PROVIDER_ID
                        : purchase.providerPaymentId(),
                purchase.hasProof(), REASON_NOT_KEPT, sessions);
    }

    private static String studentLabel(String name, String userId) {
        return name == null || name.isBlank() ? shortId(userId) : name;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static String orNoData(String value) {
        return value == null || value.isBlank() ? NO_DATA : value;
    }

    private static String purchaseType(String type) {
        if (type == null) {
            return NO_DATA;
        }
        return switch (type) {
            case "MONTHLY" -> "Mensual";
            case "INDIVIDUAL" -> "Clase individual";
            default -> NO_DATA;
        };
    }

    private static String method(String method) {
        if (method == null) {
            return NO_DATA;
        }
        return switch (method) {
            case "BANK_TRANSFER" -> "Transferencia";
            case "MERCADO_PAGO" -> "Mercado Pago";
            default -> NO_DATA;
        };
    }

    private static String shortId(String userId) {
        if (userId == null || userId.isBlank()) {
            return NO_DATA;
        }
        return userId.length() > SHORT_ID_LENGTH ? userId.substring(0, SHORT_ID_LENGTH) : userId;
    }

    private static String amount(BigDecimal amount, String currency) {
        NumberFormat format = NumberFormat.getNumberInstance(AR);
        format.setMinimumFractionDigits(2);
        return format.format(amount) + " " + currency;
    }

    private static String modality(PaymentModality modality) {
        return switch (modality) {
            case PHYSICAL -> "Presencial";
            case VIRTUAL -> "Virtual";
            case UNKNOWN -> NO_DATA;
        };
    }

    private static String status(PaymentStatusType status) {
        return switch (status) {
            case AWAITING_PROVIDER -> "Esperando al proveedor de pago";
            case AWAITING_MANUAL_VERIFICATION -> "Pendiente de verificación";
            case RECONCILIATION_REQUIRED -> "Requiere conciliación";
            case COMPLETED -> "Aprobado";
            case REJECTED -> "Rechazado";
            case CANCELLED -> "Cancelado";
            case EXPIRED -> "Vencido";
            case UNKNOWN -> NO_DATA;
        };
    }
}
