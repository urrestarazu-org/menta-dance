package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.usecase.DeviceResult;
import com.menta.bff.application.usecase.DeviceRow;
import com.menta.bff.infrastructure.web.filter.TokenRefreshFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;

/**
 * Shared pieces of the QR readers screens (#372): paths, the access token, the no-cache headers, the page that shows a
 * secret once and the problem page of the confirmation pages.
 */
final class DeviceScreens {

    static final String LIST_PATH = "/gestion/dispositivos";
    static final String SAVED_ATTRIBUTE = "deviceSaved";
    static final String ERROR_ATTRIBUTE = "deviceError";
    static final String NOT_FOUND = "No encontramos ese lector.";
    static final String INVALID = "Revisá los datos e intentá de nuevo.";

    private static final String SECRET_VIEW = "gestion/dispositivos/secreto";
    private static final String PROBLEM_VIEW = "gestion/dispositivos/problem";

    private DeviceScreens() {
    }

    static String accessToken(HttpServletRequest request) {
        return (String) request.getAttribute(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE);
    }

    /** Every page of the section is about the academy's credentials: none may be stored by a browser or a proxy. */
    static void noStore(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setHeader(HttpHeaders.PRAGMA, "no-cache");
    }

    /**
     * Renders the secret straight into the response of the POST that obtained it: it never travels in a redirect, a
     * flash attribute, the session or a URL, and the response is {@code no-store}.
     */
    static String secretPage(DeviceResult result, boolean rotated, Model model) {
        model.addAttribute("device", result.device());
        model.addAttribute("secret", result.secret());
        model.addAttribute("rotated", rotated);
        model.addAttribute("pageTitle", rotated ? "Nuevo secreto del lector" : "Lector registrado");
        return SECRET_VIEW;
    }

    /**
     * Shows a confirmation page for the device that {@code lookup} found, or the problem page that names why it could
     * not be read: a malformed id and a missing device are a 404, anything else a 503.
     */
    static String confirmation(DeviceResult lookup, String view, Model model, HttpServletResponse response) {
        if (lookup.outcome() == DeviceResult.Outcome.SUCCESS) {
            DeviceRow device = lookup.device();
            model.addAttribute("device", device);
            return view;
        }
        if (lookup.outcome() == DeviceResult.Outcome.NOT_FOUND || lookup.outcome() == DeviceResult.Outcome.INVALID) {
            return problem(model, response, HttpStatus.NOT_FOUND, "Lector no encontrado",
                    "No encontramos ese lector. Puede que el enlace esté incompleto o que el lector ya no exista.");
        }
        return problem(model, response, HttpStatus.SERVICE_UNAVAILABLE, "No pudimos cargar el lector",
                "No pudimos cargar el lector en este momento. Probá de nuevo en unos minutos.");
    }

    private static String problem(
            Model model, HttpServletResponse response, HttpStatus status, String title, String message) {
        response.setStatus(status.value());
        model.addAttribute("problemTitle", title);
        model.addAttribute("problemMessage", message);
        return PROBLEM_VIEW;
    }
}
