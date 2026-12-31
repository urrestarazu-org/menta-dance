package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.usecase.DeviceResult;
import com.menta.bff.application.usecase.GetDeviceUseCase;
import com.menta.bff.application.usecase.RotateDeviceSecretUseCase;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Administrator's secret rotation of a QR reader (#372): a confirmation page
 * ({@code GET /gestion/dispositivos/{id}/rotar-secreto}) and the POST that confirms it. Access is restricted to
 * {@code ADMIN} in {@code BffSecurityConfig}; the Physical API makes the real decision. A revoked reader is shown as
 * such and offers no confirmation.
 *
 * <p>The new secret is rendered straight from the POST's response, exactly as the registration does: never in a
 * redirect, a URL, a flash attribute, the session or a log, and {@code no-store}. Reloading that page rotates again,
 * which only makes the secret shown before stop working. Every failure is Post/Redirect/Get to the list with a one-time
 * alert; the API's answer never reaches the browser.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class ManagementDeviceSecretController {

    static final String REVOKED = "El lector está revocado: no se puede rotar su secreto.";
    static final String UNAVAILABLE = "No pudimos rotar el secreto. Probá de nuevo en unos minutos.";

    private static final String PATH = DeviceScreens.LIST_PATH + "/{id}/rotar-secreto";
    private static final String CONFIRM_VIEW = "gestion/dispositivos/rotar";

    private final GetDeviceUseCase getDeviceUseCase;
    private final RotateDeviceSecretUseCase rotateDeviceSecretUseCase;

    @GetMapping(PATH)
    public String confirmation(
            @PathVariable String id, HttpServletRequest request, HttpServletResponse response, Model model) {
        DeviceScreens.noStore(response);
        DeviceResult lookup = getDeviceUseCase.execute(DeviceScreens.accessToken(request), id);
        return DeviceScreens.confirmation(lookup, CONFIRM_VIEW, model, response);
    }

    @PostMapping(PATH)
    public String rotate(
            @PathVariable String id, HttpServletRequest request, HttpServletResponse response, Model model,
            RedirectAttributes redirectAttributes) {
        DeviceScreens.noStore(response);
        DeviceResult result = rotateDeviceSecretUseCase.execute(DeviceScreens.accessToken(request), id);
        if (result.outcome() == DeviceResult.Outcome.SUCCESS) {
            return DeviceScreens.secretPage(result, true, model);
        }
        redirectAttributes.addFlashAttribute(DeviceScreens.ERROR_ATTRIBUTE, switch (result.outcome()) {
            case NOT_FOUND -> DeviceScreens.NOT_FOUND;
            case REVOKED -> REVOKED;
            case INVALID -> DeviceScreens.INVALID;
            default -> UNAVAILABLE;
        });
        return "redirect:" + DeviceScreens.LIST_PATH;
    }
}
