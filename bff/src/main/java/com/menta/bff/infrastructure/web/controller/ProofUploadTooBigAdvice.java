package com.menta.bff.infrastructure.web.controller;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * Turns a proof of transfer over the multipart limit ({@code spring.servlet.multipart}, aligned with
 * the 5 MB the Billing API accepts) into the Spanish "invalid proof" notice that leads back to the
 * instructions of its origin (#553, #362).
 *
 * <p>An advice, not a controller {@code @ExceptionHandler}: the body is rejected while the multipart
 * request is parsed, before any handler is chosen, so only an advice is consulted. Verified over real
 * HTTP ({@code ProofUploadSizeLimitIntegrationTest}): the container answers the original request with
 * a 413 before the dispatcher runs, and the exception surfaces again in the {@code /error} dispatch,
 * where the original path is a request attribute. The origin is told by that path. No other route of
 * the BFF accepts multipart; one that did would get a plain 413 notice.
 * </p>
 */
@ControllerAdvice
public class ProofUploadTooBigAdvice {

    /** Renders the notice of the origin whose proof route was posted to. */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public String proofTooBig(HttpServletRequest request, HttpServletResponse response, Model model) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        String path = originalUri(request).substring(request.getContextPath().length());
        for (BankTransferFlow.Origin origin : new BankTransferFlow.Origin[] {
            BankTransferFlow.PHYSICAL, BankTransferFlow.SUBSCRIPTION}) {
            if (origin.proofPath().equals(path)) {
                return BankTransferFlow.proofTooBig(origin, response, model);
            }
        }
        response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
        model.addAttribute("failure", true);
        model.addAttribute("breadcrumbHref", "/");
        model.addAttribute("breadcrumbLabel", "Inicio");
        return PurchaseFlowErrors.notice(model, "Archivo demasiado grande",
                "El archivo supera el tamaño máximo permitido.", "/", "Volver al inicio");
    }

    /** The path the browser posted to, also inside the error dispatch that follows a container rejection. */
    private static String originalUri(HttpServletRequest request) {
        Object original = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        if (request.getDispatcherType() == DispatcherType.ERROR && original instanceof String uri) {
            return uri;
        }
        return request.getRequestURI();
    }
}
