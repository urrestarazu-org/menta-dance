package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.usecase.SubmitPaymentProofUseCase;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

/**
 * Instructions page and proof upload of a subscription paid by bank transfer (#362). The transfer is
 * started by {@code POST /suscripciones} ({@link SubscriptionController}); these are the steps of
 * {@link BankTransferFlow}, the same ones the physical class purchase uses, with the subscription
 * wording. Students only: the security config says so.
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class SubscriptionBankTransferController {

    private static final String TRANSFER_PATH = "/suscripciones/transferencia";

    private final SubmitPaymentProofUseCase submitPaymentProofUseCase;

    /** Shows the instructions of the latest subscription transfer started in this session. */
    @GetMapping(TRANSFER_PATH)
    public String instructions(HttpServletResponse response, HttpSession session, Model model) {
        return BankTransferFlow.instructions(BankTransferFlow.SUBSCRIPTION, response, session, model);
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
        return BankTransferFlow.uploadProof(BankTransferFlow.SUBSCRIPTION, submitPaymentProofUseCase, paymentId,
                file, request, response, model);
    }
}
