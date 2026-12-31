package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.usecase.DeviceResult;
import com.menta.bff.application.usecase.RegisterDeviceUseCase;
import com.menta.bff.infrastructure.web.dto.RegisterDeviceForm;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Administrator's QR reader registration, {@code GET /gestion/dispositivos/nuevo} and {@code POST
 * /gestion/dispositivos} (#372). Access is restricted to {@code ADMIN} in {@code BffSecurityConfig}; the Physical API
 * makes the real decision with the session's access token.
 *
 * <p>The API answers a registration with the reader's secret, once. That secret is rendered straight from this POST's
 * response: it never travels in a redirect, a URL, a flash attribute, the session or a log, and the page is
 * {@code no-store}. Reloading that page submits the POST again (the browser asks first), which registers another
 * reader with another secret; the one shown before keeps working and can be revoked from the list. A failure comes
 * back to the form with what was typed: a local error or a past expiry as field errors, a rejection by the API as a
 * general error, an outage as a 503 notice. The API's answer (its body, its code) never reaches the browser.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class ManagementDeviceRegisterController {

    static final String EXPIRY_IN_PAST = "Elegí un día de hoy en adelante";
    static final String UNAVAILABLE = "No pudimos registrar el lector. Probá de nuevo en unos minutos.";

    private static final String FORM_VIEW = "gestion/dispositivos/new";

    private final RegisterDeviceUseCase registerDeviceUseCase;

    @GetMapping(DeviceScreens.LIST_PATH + "/nuevo")
    public String form(HttpServletResponse response, Model model) {
        DeviceScreens.noStore(response);
        model.addAttribute("form", new RegisterDeviceForm());
        return FORM_VIEW;
    }

    @PostMapping(DeviceScreens.LIST_PATH)
    public String register(
            @Valid @ModelAttribute("form") RegisterDeviceForm form,
            BindingResult bindingResult,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model) {
        DeviceScreens.noStore(response);
        if (bindingResult.hasErrors()) {
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            return FORM_VIEW;
        }
        DeviceResult result = registerDeviceUseCase.execute(DeviceScreens.accessToken(request), form.getName(),
                form.getLocation(), form.parsedExpiresOn());
        switch (result.outcome()) {
            case SUCCESS -> {
                return DeviceScreens.secretPage(result, false, model);
            }
            case EXPIRY_IN_PAST -> {
                bindingResult.rejectValue("expiresOnValid", "expiresOn.past", EXPIRY_IN_PAST);
                response.setStatus(HttpStatus.BAD_REQUEST.value());
            }
            case INVALID -> {
                model.addAttribute("formError", DeviceScreens.INVALID);
                response.setStatus(HttpStatus.BAD_REQUEST.value());
            }
            default -> {
                model.addAttribute("formError", UNAVAILABLE);
                response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
            }
        }
        return FORM_VIEW;
    }
}
