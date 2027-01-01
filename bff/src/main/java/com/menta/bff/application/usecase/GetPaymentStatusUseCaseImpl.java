package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.OwnPayment;
import com.menta.bff.application.port.out.BillingApiClient;
import com.menta.bff.application.port.out.PaymentApiClient;
import com.menta.bff.application.usecase.PaymentStatusPageView.Outcome;
import lombok.RequiredArgsConstructor;

/**
 * Implementation of {@link GetPaymentStatusUseCase}: ownership is enforced upstream with a 404. The
 * switch has no default branch on purpose: a new status does not compile until it has a wording.
 */
@RequiredArgsConstructor
public class GetPaymentStatusUseCaseImpl implements GetPaymentStatusUseCase {

    private static final String PENDING_VERIFICATION = "Pendiente de verificación";

    private final PaymentApiClient paymentApiClient;

    @Override
    public PaymentStatusPageView execute(String accessToken, String paymentId) {
        String id = UuidFormat.normalize(paymentId);
        if (id == null) {
            throw new BillingApiClient.NotFoundException("Payment id is not a UUID");
        }
        OwnPayment.Status status = paymentApiClient.getPaymentStatus(accessToken, id);
        return switch (status) {
            case AWAITING_MANUAL_VERIFICATION -> new PaymentStatusPageView(id, PENDING_VERIFICATION,
                    "Todavía no verificamos tu transferencia. Te avisamos cuando verifiquemos tu pago.",
                    BadgeTone.WARNING, Outcome.PENDING);
            case AWAITING_PROVIDER -> new PaymentStatusPageView(id, "Pendiente de pago",
                    "Estamos esperando la confirmación del pago. Volvé a consultar en unos minutos.",
                    BadgeTone.WARNING, Outcome.PENDING);
            case RECONCILIATION_REQUIRED -> new PaymentStatusPageView(id, "En revisión",
                    "El equipo está revisando este pago. Te avisamos cuando termine la revisión.",
                    BadgeTone.WARNING, Outcome.PENDING);
            case COMPLETED -> new PaymentStatusPageView(id, "Aprobado",
                    "Tu pago fue aprobado.", BadgeTone.SUCCESS, Outcome.APPROVED);
            case REJECTED -> new PaymentStatusPageView(id, "Rechazado",
                    "Tu pago fue rechazado. Podés volver a intentarlo.", BadgeTone.DANGER, Outcome.REJECTED);
            case CANCELLED -> new PaymentStatusPageView(id, "Cancelado",
                    "Este pago fue cancelado. Si querés, podés iniciar uno nuevo.", BadgeTone.NEUTRAL,
                    Outcome.CLOSED);
            case EXPIRED -> new PaymentStatusPageView(id, "Vencido",
                    "Este pago venció antes de completarse. Si querés, podés iniciar uno nuevo.",
                    BadgeTone.NEUTRAL, Outcome.CLOSED);
            case UNKNOWN -> new PaymentStatusPageView(id, "Estado desconocido",
                    "Todavía no podemos mostrar el estado de este pago. Volvé a consultar más tarde.",
                    BadgeTone.NEUTRAL, Outcome.PENDING);
        };
    }
}
