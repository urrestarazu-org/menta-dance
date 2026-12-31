package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.usecase.DeviceResult;
import com.menta.bff.application.usecase.GetDeviceUseCase;
import com.menta.bff.application.usecase.RevokeDeviceUseCase;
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
 * Administrator's revocation of a QR reader (#372): a confirmation page
 * ({@code GET /gestion/dispositivos/{id}/revocar}) and the POST that confirms it. Access is restricted to
 * {@code ADMIN} in {@code BffSecurityConfig}; the Physical API makes the real decision. A revoked reader is shown as
 * such and offers no confirmation. The outcome is Post/Redirect/Get to the list with a one-time notice; the API's
 * answer never reaches the browser.
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class ManagementDeviceRevokeController {

    static final String REVOKED_MESSAGE = "Revocamos el lector «%s». Ya no se acepta para registrar asistencia.";
    static final String ALREADY_REVOKED = "El lector ya estaba revocado.";
    static final String UNAVAILABLE = "No pudimos revocar el lector. Probá de nuevo en unos minutos.";

    private static final String PATH = DeviceScreens.LIST_PATH + "/{id}/revocar";
    private static final String CONFIRM_VIEW = "gestion/dispositivos/revocar";

    private final GetDeviceUseCase getDeviceUseCase;
    private final RevokeDeviceUseCase revokeDeviceUseCase;

    @GetMapping(PATH)
    public String confirmation(
            @PathVariable String id, HttpServletRequest request, HttpServletResponse response, Model model) {
        DeviceScreens.noStore(response);
        DeviceResult lookup = getDeviceUseCase.execute(DeviceScreens.accessToken(request), id);
        return DeviceScreens.confirmation(lookup, CONFIRM_VIEW, model, response);
    }

    @PostMapping(PATH)
    public String revoke(
            @PathVariable String id, HttpServletRequest request, HttpServletResponse response,
            RedirectAttributes redirectAttributes) {
        DeviceScreens.noStore(response);
        DeviceResult result = revokeDeviceUseCase.execute(DeviceScreens.accessToken(request), id);
        if (result.outcome() == DeviceResult.Outcome.SUCCESS) {
            redirectAttributes.addFlashAttribute(DeviceScreens.SAVED_ATTRIBUTE,
                    REVOKED_MESSAGE.formatted(result.device().name()));
        } else {
            redirectAttributes.addFlashAttribute(DeviceScreens.ERROR_ATTRIBUTE, switch (result.outcome()) {
                case NOT_FOUND -> DeviceScreens.NOT_FOUND;
                case REVOKED -> ALREADY_REVOKED;
                case INVALID -> DeviceScreens.INVALID;
                default -> UNAVAILABLE;
            });
        }
        return "redirect:" + DeviceScreens.LIST_PATH;
    }
}
