package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.port.out.BillingApiClient;
import com.menta.bff.application.port.out.PhysicalPurchaseApiClient;
import com.menta.bff.application.usecase.BankTransferInstructionsView;
import com.menta.bff.application.usecase.PayPhysicalPurchaseByTransferUseCase;
import com.menta.bff.application.usecase.SubmitPaymentProofUseCase;
import com.menta.bff.infrastructure.web.dto.PhysicalPurchaseForm;
import com.menta.bff.infrastructure.web.filter.TokenRefreshFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriUtils;

/**
 * Web purchase of a physical class by bank transfer (#553): show where to transfer and forward the
 * proof of transfer. It only navigates and shows: the Billing API verifies the payment and decides
 * the accreditation, so a proof upload is worded as "we will verify it", never as "paid".
 *
 * <p>The instructions page and the proof upload are the steps of {@link BankTransferFlow}, shared with
 * the subscription paid by transfer (#362); this controller only starts the class transfer. The
 * instructions are kept in the server-side session (the latest transfer only) so the page survives a
 * reload and every proof failure can lead back to it. Neither the file content nor the access token is
 * ever logged.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class PhysicalBankTransferController {

    /** Session attribute holding the instructions (field name to value) of the latest transfer. */
    static final String TRANSFER_SESSION_ATTRIBUTE = BankTransferFlow.PHYSICAL.sessionAttribute();

    private static final String TRANSFER_PATH = "/compras/transferencia";
    private static final String CLASSES_PATH = "/classes";

    private final PayPhysicalPurchaseByTransferUseCase payByTransferUseCase;
    private final SubmitPaymentProofUseCase submitPaymentProofUseCase;

    /** Starts the transfer payment, keeps its instructions and redirects to the instructions page. */
    @PostMapping(TRANSFER_PATH)
    public String start(
            @Valid @ModelAttribute("form") PhysicalPurchaseForm form,
            BindingResult bindingResult,
            HttpServletRequest request,
            HttpServletResponse response,
            HttpSession session,
            Model model
    ) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        String back = classPath(form.getCourseId());
        if (bindingResult.hasErrors()) {
            return PurchaseFlowErrors.apply(
                    new PhysicalPurchaseApiClient.InvalidRequestException("invalid purchase form"),
                    model, response, back, "Volver a la clase");
        }
        try {
            BankTransferInstructionsView view = payByTransferUseCase.start(
                    (String) request.getAttribute(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE),
                    form.getQuoteId(), form.getIdempotencyKey());
            Map<String, String> fields = BankTransferFlow.fields(view, null);
            session.setAttribute(TRANSFER_SESSION_ATTRIBUTE, fields);
            return "redirect:" + TRANSFER_PATH;
        } catch (PhysicalPurchaseApiClient.PurchaseFailureException
                 | BillingApiClient.NotFoundException
                 | BillingApiClient.ServiceUnavailableException e) {
            return PurchaseFlowErrors.apply(e, model, response, back, "Volver a la clase");
        }
    }

    /** Shows the instructions of the latest transfer started in this session. */
    @GetMapping(TRANSFER_PATH)
    public String instructions(HttpServletResponse response, HttpSession session, Model model) {
        return BankTransferFlow.instructions(BankTransferFlow.PHYSICAL, response, session, model);
    }

    /**
     * Forwards the proof of transfer; the API validates its type, size and content. A file over the
     * multipart limit never gets here: {@link ProofUploadTooBigAdvice} answers it.
     */
    @PostMapping(TRANSFER_PATH + "/comprobante")
    public String uploadProof(
            @RequestParam(required = false) String paymentId,
            @RequestParam(value = "file", required = false) MultipartFile file,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model
    ) {
        return BankTransferFlow.uploadProof(BankTransferFlow.PHYSICAL, submitPaymentProofUseCase, paymentId, file,
                request, response, model);
    }

    private static String classPath(String courseId) {
        if (courseId == null || courseId.isBlank()) {
            return CLASSES_PATH;
        }
        return CLASSES_PATH + "/" + UriUtils.encodePathSegment(courseId, StandardCharsets.UTF_8);
    }
}
