package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.dto.PaymentProofFile;
import com.menta.bff.application.port.out.BillingApiClient;
import com.menta.bff.application.port.out.PaymentApiClient;
import com.menta.bff.application.usecase.BankTransferInstructionsView;
import com.menta.bff.application.usecase.SubmitPaymentProofUseCase;
import com.menta.bff.infrastructure.web.filter.TokenRefreshFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * The bank transfer flow shared by its two origins, the physical class purchase (#553) and the
 * subscription (#362): keep the instructions of the latest transfer in the server-side session, show
 * them with the proof form, forward the proof and lead to the payment status. Each origin only brings
 * its paths and its wording ({@link Origin}); the steps are the same.
 *
 * <p>It only navigates and shows: the Billing API verifies the payment and decides, so a proof upload
 * is worded as "we will verify it", never as "paid" or "active". The proof file is read into memory,
 * forwarded and dropped: it is never written anywhere, and neither its content nor the access token is
 * ever logged.
 * </p>
 */
final class BankTransferFlow {

    /** Name of the instructions page template. */
    static final String INSTRUCTIONS_VIEW = "purchase-transfer";

    /** Path of the status page of one payment. */
    static final String STATUS_PATH = "/compras/estado";

    private static final String BACK_TO_INSTRUCTIONS = "Volver a las instrucciones";
    private static final Pattern PAYMENT_ID = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /** The physical class purchase (#553); its paths and wording are the ones it always had. */
    static final Origin PHYSICAL = new Origin(
            "com.menta.bff.BANK_TRANSFER", "/compras/transferencia", "/classes", "Clases presenciales",
            "Tu lugar se confirma después de verificar el pago. Subir el comprobante nos ayuda a hacerlo "
                    + "más rápido.",
            "Recibimos tu comprobante y lo vamos a verificar. Tu lugar se confirma después de verificar el pago.",
            "Ver clases presenciales", "/mis-clases", "Ver mis clases", false);

    /** The subscription to a plan (#362). */
    static final Origin SUBSCRIPTION = new Origin(
            "com.menta.bff.SUBSCRIPTION_BANK_TRANSFER", "/suscripciones/transferencia", "/plans", "Planes",
            "Tu suscripción se activa cuando verifiquemos el pago. Subir el comprobante nos ayuda a hacerlo "
                    + "más rápido; te avisamos cuando verifiquemos tu pago.",
            "Recibimos tu comprobante y lo vamos a verificar. Te avisamos cuando verifiquemos tu pago.",
            "Ver planes", "/dashboard", "Ir a mi panel", true);

    private BankTransferFlow() {
    }

    /**
     * What sets one origin of the flow apart.
     *
     * @param sessionAttribute session attribute holding its latest transfer (field name to value)
     * @param instructionsPath path of its instructions page; the proof is posted to {@code /comprobante} under it
     * @param homePath         where it starts, and where a page without a transfer leads
     * @param homeLabel        breadcrumb label of {@code homePath}
     * @param pendingNote      what happens after the transfer, shown above the proof form
     * @param proofReceived    notice shown once the proof is forwarded
     * @param retryLabel       label of the link back to {@code homePath}
     * @param approvedPath     where an approved payment leads
     * @param approvedLabel    label of the link to {@code approvedPath}
     * @param statusAfterProof whether the notice after the proof leads to the payment status instead of home
     */
    record Origin(
            String sessionAttribute, String instructionsPath, String homePath, String homeLabel,
            String pendingNote, String proofReceived, String retryLabel, String approvedPath,
            String approvedLabel, boolean statusAfterProof) {

        /** Path the proof form posts to. */
        String proofPath() {
            return instructionsPath + "/comprobante";
        }
    }

    /**
     * The session fields of a started transfer, as the instructions page reads them.
     *
     * @param view     the instructions
     * @param planName name of the plan paid, or {@code null} when there is none or it is unknown
     * @return field name to value; a missing plan name is left out
     */
    static Map<String, String> fields(BankTransferInstructionsView view, String planName) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("paymentId", view.paymentId());
        fields.put("cbu", view.cbu());
        fields.put("alias", view.alias());
        fields.put("holder", view.holder());
        fields.put("cuit", view.cuit());
        fields.put("amountLabel", view.amountLabel());
        fields.put("reference", view.reference());
        if (planName != null && !planName.isBlank()) {
            fields.put("planName", planName);
        }
        return fields;
    }

    /** Shows the instructions of the latest transfer of the origin, or leads to its home without one. */
    static String instructions(Origin origin, HttpServletResponse response, HttpSession session, Model model) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        Object transfer = session.getAttribute(origin.sessionAttribute());
        if (!(transfer instanceof Map<?, ?> fields)) {
            return "redirect:" + origin.homePath();
        }
        model.addAttribute("transfer", fields);
        model.addAttribute("homeHref", origin.homePath());
        model.addAttribute("homeLabel", origin.homeLabel());
        model.addAttribute("pendingNote", origin.pendingNote());
        model.addAttribute("proofAction", origin.proofPath());
        Object paymentId = fields.get("paymentId");
        if (paymentId instanceof String id && PAYMENT_ID.matcher(id).matches()) {
            model.addAttribute("statusHref", statusPath(id));
        }
        return INSTRUCTIONS_VIEW;
    }

    /**
     * Forwards the proof of transfer; the API validates its type, size and content. Every failure
     * leads back to the instructions, except a payment that no longer expects a proof.
     */
    static String uploadProof(
            Origin origin, SubmitPaymentProofUseCase useCase, String paymentId, MultipartFile file,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        if (paymentId == null || !PAYMENT_ID.matcher(paymentId).matches() || file == null || file.isEmpty()) {
            return rejected(origin, response, model, "no proof file");
        }
        try {
            useCase.execute(accessToken(request), paymentId, toProof(file));
        } catch (BillingApiClient.NotFoundException e) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            breadcrumb(origin, model);
            return PurchaseFlowErrors.notice(model, "Pago no encontrado",
                    "No encontramos este pago o ya no espera un comprobante. Si ya lo enviaste, "
                            + "lo estamos verificando.", origin.homePath(), origin.retryLabel());
        } catch (PaymentApiClient.PaymentFailureException | BillingApiClient.ServiceUnavailableException e) {
            breadcrumb(origin, model);
            return PurchaseFlowErrors.apply(e, model, response, origin.instructionsPath(), BACK_TO_INSTRUCTIONS);
        }
        breadcrumb(origin, model);
        return origin.statusAfterProof()
                ? PurchaseFlowErrors.notice(model, "Recibimos tu comprobante", origin.proofReceived(),
                        statusPath(paymentId), "Ver el estado del pago")
                : PurchaseFlowErrors.notice(model, "Recibimos tu comprobante", origin.proofReceived(),
                        origin.homePath(), origin.retryLabel());
    }

    /** A file over the multipart limit is a rejected proof, not a server error. */
    static String proofTooBig(Origin origin, HttpServletResponse response, Model model) {
        return rejected(origin, response, model, "proof too big");
    }

    /** Path of the status page of a payment, its id encoded as a query value. */
    static String statusPath(String paymentId) {
        return UriComponentsBuilder.fromPath(STATUS_PATH).queryParam("paymentId", paymentId)
                .encode().build().toUriString();
    }

    private static String rejected(Origin origin, HttpServletResponse response, Model model, String reason) {
        breadcrumb(origin, model);
        return PurchaseFlowErrors.apply(new PaymentApiClient.ProofRejectedException(reason),
                model, response, origin.instructionsPath(), BACK_TO_INSTRUCTIONS);
    }

    /** The notice breadcrumb names the home of the origin (the physical one is also the notice default). */
    private static void breadcrumb(Origin origin, Model model) {
        model.addAttribute("breadcrumbHref", origin.homePath());
        model.addAttribute("breadcrumbLabel", origin.homeLabel());
    }

    private static PaymentProofFile toProof(MultipartFile file) {
        try {
            String contentType = file.getContentType() == null ? "application/octet-stream" : file.getContentType();
            return new PaymentProofFile(file.getOriginalFilename(), contentType, file.getBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the uploaded proof", e);
        }
    }

    private static String accessToken(HttpServletRequest request) {
        return (String) request.getAttribute(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE);
    }
}
