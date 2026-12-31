package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.usecase.DevicesListView;
import com.menta.bff.application.usecase.ListDevicesUseCase;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Administrator's QR readers list, {@code GET /gestion/dispositivos} (#372, US-PHYSICAL-007). Access is restricted to
 * {@code ADMIN} in {@code BffSecurityConfig}; the Physical API makes the real decision with the session's access token.
 *
 * <p>The API returns the whole fleet in one answer, without paging and without a «last used» moment, so the page shows
 * every device on one table and has no such column. When the API fails the page answers 503 with a notice. The page
 * is never cached.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class ManagementDevicesController {

    private static final String LIST_VIEW = "gestion/dispositivos/list";

    private final ListDevicesUseCase listDevicesUseCase;

    @GetMapping(DeviceScreens.LIST_PATH)
    public String list(HttpServletRequest request, HttpServletResponse response, Model model) {
        DeviceScreens.noStore(response);
        DevicesListView devices = listDevicesUseCase.execute(DeviceScreens.accessToken(request));
        if (devices.unavailable()) {
            response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        }
        model.addAttribute("devices", devices);
        return LIST_VIEW;
    }
}
