package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.dto.UserRole;
import com.menta.bff.application.usecase.GetUserDetailUseCase;
import com.menta.bff.application.usecase.GetUserSubscriptionsUseCase;
import com.menta.bff.application.usecase.UserDetailView;
import com.menta.bff.infrastructure.web.filter.TokenRefreshFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Administrator's detail page of an account, {@code GET /gestion/usuarios/{id}} (#911): its data, the role change,
 * the password actions its status allows and its latest changes. Access is restricted to {@code ADMIN} in
 * {@code BffSecurityConfig}; the Auth API makes the real decision with the session's access token. The literal
 * {@code /gestion/usuarios/nuevo} of the creation form is a more specific mapping, so it always wins over this one.
 *
 * <p>The page holds personal data and the history of a third person, so it is never cached. An id that is not a
 * UUID, or an account the API does not know, is a 404 notice; an outage is a 503 notice with a retry link. The API's
 * answer never reaches the browser. The list state the administrator came from travels as {@code filterRole},
 * {@code q} and {@code page} and is handed to every form and link of the page.
 * </p>
 *
 * <p>The «Suscripciones» section (#371) comes from the Billing API, read only for an account that exists. When it
 * cannot be read the rest of the page still renders, with a notice in that section instead of an empty list.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class ManagementUserDetailController {

    static final String NOT_FOUND = "No encontramos esa cuenta.";
    static final String UNAVAILABLE = "No pudimos cargar la cuenta en este momento. Probá de nuevo en unos minutos.";

    private static final String DETAIL_VIEW = "gestion/usuarios/detail";
    private static final String PROBLEM_VIEW = "gestion/usuarios/problem";

    private final GetUserDetailUseCase getUserDetailUseCase;
    private final GetUserSubscriptionsUseCase getUserSubscriptionsUseCase;

    @GetMapping("/gestion/usuarios/{id}")
    public String detail(
            @PathVariable String id,
            @RequestParam(name = "filterRole", required = false) String filterRole,
            @RequestParam(name = "q", required = false) String text,
            @RequestParam(required = false) String page,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        ManagementUsersListState state = ManagementUsersListState.of(filterRole, text, page);
        model.addAttribute("listState", state);
        String accessToken = (String) request.getAttribute(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE);
        UserDetailView user = getUserDetailUseCase.execute(accessToken, id);
        if (user.outcome() == UserDetailView.Outcome.FOUND) {
            model.addAttribute("user", user);
            model.addAttribute("roles", UserRole.values());
            model.addAttribute("subscriptions", getUserSubscriptionsUseCase.execute(accessToken, user.id()));
            return DETAIL_VIEW;
        }
        if (user.outcome() == UserDetailView.Outcome.NOT_FOUND) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            model.addAttribute("problemTitle", "Cuenta no encontrada");
            model.addAttribute("problemMessage", NOT_FOUND);
        } else {
            response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
            model.addAttribute("problemTitle", "Cuenta no disponible");
            model.addAttribute("problemMessage", UNAVAILABLE);
            model.addAttribute("retryUrl", state.detailUrl(ManagementUserRoleController.normalizedId(id)));
        }
        return PROBLEM_VIEW;
    }
}
