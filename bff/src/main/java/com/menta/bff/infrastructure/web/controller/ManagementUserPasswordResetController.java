package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.dto.PasswordResetKind;
import com.menta.bff.application.usecase.IssuePasswordResetResult;
import com.menta.bff.application.usecase.IssuePasswordResetUseCase;
import com.menta.bff.infrastructure.web.filter.TokenRefreshFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Administrator's password reset of an account, {@code POST /gestion/usuarios/{id}/restablecer-contrasena} (#911),
 * submitted by the two forms of the «Contraseña» section of the account's detail page. Access is
 * restricted to {@code ADMIN} in {@code BffSecurityConfig}; the Auth API makes the real decision with the session's
 * access token. The administrator never learns nor sets the password: the account owner chooses it.
 *
 * <p>The email delivery and every failure are Post/Redirect/Get to the account's detail page, keeping the list state
 * the administrator came from (an id that is not a UUID goes back to the list), where the outcome is shown once
 * from a flash attribute. The link delivery is not: the
 * single-use link is rendered straight from this POST's response, so it never travels in a URL, a flash attribute,
 * the session or a log, and the page is {@code no-store}. Reloading that page submits the POST again, which issues
 * a new link and invalidates the one shown before; that is acceptable, since the old one was never used. The API's
 * answer (its body, its code) never reaches the browser.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class ManagementUserPasswordResetController {

    static final String EMAIL_SENT_TO = "Enviamos el correo de %s a %s.";
    static final String EMAIL_SENT = "Enviamos el correo de %s.";
    static final String NOT_FOUND = "No encontramos esa cuenta.";
    static final String DEMO = "Las cuentas de demostración no admiten restablecer la contraseña.";
    static final String NOT_ELIGIBLE =
            "La cuenta está inactiva, suspendida o bloqueada: no se puede restablecer su contraseña.";
    static final String INVALID = "Revisá los datos e intentá de nuevo.";
    static final String UNAVAILABLE = "No pudimos restablecer la contraseña. Probá de nuevo en unos minutos.";

    private static final String LINK_VIEW = "gestion/usuarios/enlace";

    private final IssuePasswordResetUseCase issuePasswordResetUseCase;

    @PostMapping("/gestion/usuarios/{id}/restablecer-contrasena")
    public String issue(
            @PathVariable String id,
            @RequestParam(required = false) String delivery,
            @RequestParam(required = false) String email,
            @RequestParam(name = "filterRole", required = false) String filterRole,
            @RequestParam(name = "q", required = false) String text,
            @RequestParam(required = false) String page,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model,
            RedirectAttributes redirectAttributes) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setHeader(HttpHeaders.PRAGMA, "no-cache");
        String accessToken = (String) request.getAttribute(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE);
        IssuePasswordResetResult result = issuePasswordResetUseCase.execute(accessToken, id, delivery, email);
        String backUrl = ManagementUsersListState.of(filterRole, text, page)
                .detailUrl(ManagementUserRoleController.normalizedId(id));
        if (result.outcome() == IssuePasswordResetResult.Outcome.LINK_ISSUED) {
            model.addAttribute("link", result.link());
            model.addAttribute("expiresLabel", result.expiresLabel());
            model.addAttribute("email", result.email());
            model.addAttribute("activation", result.kind() == PasswordResetKind.ACTIVATION);
            model.addAttribute("backUrl", backUrl);
            return LINK_VIEW;
        }
        if (result.outcome() == IssuePasswordResetResult.Outcome.EMAIL_SENT) {
            redirectAttributes.addFlashAttribute("passwordResetSent", sentMessage(result));
        } else {
            redirectAttributes.addFlashAttribute("passwordResetError", errorMessage(result.outcome()));
        }
        return "redirect:" + backUrl;
    }

    private static String sentMessage(IssuePasswordResetResult result) {
        String mail = result.kind() == PasswordResetKind.ACTIVATION ? "activación" : "restablecimiento";
        return result.email() == null ? EMAIL_SENT.formatted(mail) : EMAIL_SENT_TO.formatted(mail, result.email());
    }

    private static String errorMessage(IssuePasswordResetResult.Outcome outcome) {
        return switch (outcome) {
            case USER_NOT_FOUND -> NOT_FOUND;
            case DEMO -> DEMO;
            case NOT_ELIGIBLE -> NOT_ELIGIBLE;
            case INVALID -> INVALID;
            default -> UNAVAILABLE;
        };
    }
}
