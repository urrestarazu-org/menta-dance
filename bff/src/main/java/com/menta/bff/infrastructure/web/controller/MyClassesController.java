package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.usecase.GetAttendanceHistoryUseCase;
import com.menta.bff.application.usecase.GetUpcomingClassesUseCase;
import com.menta.bff.infrastructure.web.filter.TokenRefreshFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * "Mis clases" page of a student (#366, US-PHYSICAL-002): upcoming classes with a confirmed spot and the
 * attendance history of one month.
 *
 * <p>Only a student may open it: {@code BffSecurityConfig} answers 403 to any other role and sends an anonymous
 * visitor to the login before this controller runs. The student is always the owner of the access token the
 * {@link TokenRefreshFilter} put on the request: no student id is read from the request nor sent upstream. The
 * month comes as the {@code mes} query parameter ({@code yyyy-MM}) of a GET form; the use case validates it and
 * falls back to the current month. Both sections are independent: each use case fails closed on its own (a missing
 * token included, with no Physical call), so a failure of either one never hides the other. The response is marked
 * {@code Cache-Control: no-store} because it carries per-user state.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class MyClassesController {

    private final GetUpcomingClassesUseCase getUpcomingClassesUseCase;
    private final GetAttendanceHistoryUseCase getAttendanceHistoryUseCase;

    /**
     * Renders the page.
     *
     * @param month    requested month as {@code yyyy-MM}, optional
     * @param request  current request, carrying the access token
     * @param response current response, marked as not cacheable
     * @param model    view model
     * @return the template name
     */
    @GetMapping("/mis-clases")
    public String myClasses(
            @RequestParam(name = "mes", required = false) String month, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        String accessToken = (String) request.getAttribute(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        model.addAttribute("upcomingClasses", getUpcomingClassesUseCase.execute(accessToken));
        model.addAttribute("attendanceHistory", getAttendanceHistoryUseCase.execute(accessToken, month));
        return "my-classes";
    }
}
