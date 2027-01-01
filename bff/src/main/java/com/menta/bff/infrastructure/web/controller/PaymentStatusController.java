package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.port.out.BillingApiClient;
import com.menta.bff.application.usecase.GetPaymentStatusUseCase;
import com.menta.bff.application.usecase.PaymentStatusPageView;
import com.menta.bff.infrastructure.web.filter.TokenRefreshFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Status page of one of the student's payments (#362), the last step of {@link BankTransferFlow}. It
 * reads {@code GET /payments/{id}} with the student's token and shows the status as text; it never
 * decides anything. A payment id that is not a UUID is a 404 without any upstream call, and a payment
 * that is not the student's is whatever the API answers (a 404), without any detail.
 *
 * <p>When the payment is the latest transfer of this session, the follow-up links are the ones of its
 * origin (the plans and the dashboard for a subscription, the classes for a class purchase); otherwise
 * they lead to the payment history. Students only: the security config says so.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class PaymentStatusController {

    private static final String HISTORY_PATH = "/dashboard/history";
    private static final String HISTORY_LABEL = "Ver historial de pagos";

    private final GetPaymentStatusUseCase getPaymentStatusUseCase;

    /** Shows where the payment stands. */
    @GetMapping(BankTransferFlow.STATUS_PATH)
    public String status(
            @RequestParam(required = false) String paymentId,
            HttpServletRequest request,
            HttpServletResponse response,
            HttpSession session,
            Model model
    ) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        PaymentStatusPageView view;
        try {
            view = getPaymentStatusUseCase.execute(
                    (String) request.getAttribute(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE), paymentId);
        } catch (BillingApiClient.NotFoundException e) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            model.addAttribute("failure", true);
            model.addAttribute("breadcrumbHref", HISTORY_PATH);
            model.addAttribute("breadcrumbLabel", "Historial");
            return PurchaseFlowErrors.notice(model, "Pago no encontrado",
                    "No encontramos este pago entre los tuyos.", HISTORY_PATH, HISTORY_LABEL);
        } catch (BillingApiClient.ServiceUnavailableException e) {
            model.addAttribute("breadcrumbHref", HISTORY_PATH);
            model.addAttribute("breadcrumbLabel", "Historial");
            return PurchaseFlowErrors.apply(e, model, response, BankTransferFlow.statusPath(paymentId), "Actualizar");
        }
        BankTransferFlow.Origin origin = originOf(view.paymentId(), session);
        model.addAttribute("payment", view);
        model.addAttribute("links", links(view, origin));
        return "payment-status";
    }

    /** The origin whose latest transfer in this session is this payment, or {@code null}. */
    private static BankTransferFlow.Origin originOf(String paymentId, HttpSession session) {
        for (BankTransferFlow.Origin origin : List.of(BankTransferFlow.SUBSCRIPTION, BankTransferFlow.PHYSICAL)) {
            if (session.getAttribute(origin.sessionAttribute()) instanceof Map<?, ?> fields
                    && paymentId.equalsIgnoreCase(String.valueOf(fields.get("paymentId")))) {
                return origin;
            }
        }
        return null;
    }

    /** Follow-up links, the main one first. */
    private static List<Link> links(PaymentStatusPageView view, BankTransferFlow.Origin origin) {
        Link history = new Link(HISTORY_PATH, HISTORY_LABEL);
        return switch (view.outcome()) {
            case PENDING -> origin == null
                    ? List.of(new Link(BankTransferFlow.statusPath(view.paymentId()), "Actualizar"), history)
                    : List.of(new Link(BankTransferFlow.statusPath(view.paymentId()), "Actualizar"),
                            new Link(origin.instructionsPath(), "Ver los datos de la transferencia"), history);
            case APPROVED -> origin == null
                    ? List.of(new Link("/dashboard", "Ir a mi panel"), history)
                    : List.of(new Link(origin.approvedPath(), origin.approvedLabel()), history);
            case REJECTED, CLOSED -> origin == null
                    ? List.of(history)
                    : List.of(new Link(origin.homePath(), origin.retryLabel()), history);
        };
    }

    /**
     * A follow-up link of the status page.
     *
     * @param href  where it leads
     * @param label its text
     */
    public record Link(String href, String label) {
    }
}
