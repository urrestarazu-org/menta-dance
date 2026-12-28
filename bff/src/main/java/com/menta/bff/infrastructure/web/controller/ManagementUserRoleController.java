package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.usecase.ChangeUserRoleResult;
import com.menta.bff.application.usecase.ChangeUserRoleUseCase;
import com.menta.bff.infrastructure.web.filter.TokenRefreshFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Administrator's role change, {@code POST /gestion/usuarios/{id}/rol} (#378, part 5b-2b), submitted by the «Rol»
 * form of the account's detail page (#911). Access is restricted to {@code ADMIN} in {@code BffSecurityConfig}; the
 * Auth API makes the real decision with the session's access token.
 *
 * <p>Every answer is Post/Redirect/Get to the account's detail page, where the outcome is shown once from a flash
 * attribute: the confirmation in a status region, each failure in an alert. The detail page keeps the list state
 * the administrator came from ({@link ManagementUsersListState}); an id that is not a UUID has no detail page and
 * goes back to the list instead. The redirect is never a URL from the client. The API's answer (its body, its code)
 * never reaches the browser, and nothing about the account but its id travels in a URL. The role change closes
 * every session of the account, so when it is the administrator's own the session is ended here and the
 * administrator goes to the login with a notice, instead of staying in a session the API already revoked.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class ManagementUserRoleController {

    static final String CHANGED_MESSAGE =
            "Cambiamos el rol de %s a %s. Se cerraron sus sesiones: tendrá que iniciar sesión de nuevo.";
    static final String LAST_ADMIN = "No se puede quitar el rol de administrador al único administrador activo.";
    static final String NOT_FOUND = "No encontramos esa cuenta.";
    static final String INVALID = "Revisá los datos e intentá de nuevo.";
    static final String UNAVAILABLE = "No pudimos cambiar el rol. Probá de nuevo en unos minutos.";

    private static final String OWN_ROLE_CHANGED_REDIRECT = "redirect:/login?roleChanged";

    private final ChangeUserRoleUseCase changeUserRoleUseCase;

    @PostMapping("/gestion/usuarios/{id}/rol")
    public String changeRole(
            @PathVariable String id,
            @RequestParam(required = false) String role,
            @RequestParam(name = "filterRole", required = false) String filterRole,
            @RequestParam(name = "q", required = false) String text,
            @RequestParam(required = false) String page,
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response,
            RedirectAttributes redirectAttributes) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        String accessToken = (String) request.getAttribute(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE);
        ChangeUserRoleResult result = changeUserRoleUseCase.execute(accessToken, id, role);
        if (result.outcome() == ChangeUserRoleResult.Outcome.CHANGED_OWN_ROLE) {
            new SecurityContextLogoutHandler().logout(request, response, authentication);
            return OWN_ROLE_CHANGED_REDIRECT;
        }
        if (result.outcome() == ChangeUserRoleResult.Outcome.CHANGED) {
            redirectAttributes.addFlashAttribute(
                    "roleChanged", CHANGED_MESSAGE.formatted(result.displayName(), result.role().getLabel()));
        } else {
            redirectAttributes.addFlashAttribute("roleChangeError", errorMessage(result.outcome()));
        }
        return "redirect:" + ManagementUsersListState.of(filterRole, text, page).detailUrl(normalizedId(id));
    }

    /** The id as the detail page names it; anything that is not a UUID yields the list instead. */
    static String normalizedId(String id) {
        return id == null ? null : id.strip().toLowerCase(java.util.Locale.ROOT);
    }

    private static String errorMessage(ChangeUserRoleResult.Outcome outcome) {
        return switch (outcome) {
            case LAST_ADMIN -> LAST_ADMIN;
            case USER_NOT_FOUND -> NOT_FOUND;
            case INVALID -> INVALID;
            default -> UNAVAILABLE;
        };
    }
}
