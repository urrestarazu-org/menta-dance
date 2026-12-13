package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.usecase.GetUserDetailUseCase;
import com.menta.bff.application.usecase.UpdateUserProfileResult;
import com.menta.bff.application.usecase.UpdateUserProfileUseCase;
import com.menta.bff.application.usecase.UserDetailView;
import com.menta.bff.infrastructure.web.dto.UpdateUserProfileForm;
import com.menta.bff.infrastructure.web.filter.TokenRefreshFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Administrator's name edit page of an account, {@code GET} and {@code POST /gestion/usuarios/{id}/editar} (#917),
 * reached from «Editar» in the «Datos de la cuenta» of the detail page. Access is restricted to {@code ADMIN} in
 * {@code BffSecurityConfig}; the Auth API makes the real decision with the session's access token.
 *
 * <p>A successful submission is Post/Redirect/Get to the account's detail page with a flash confirmation. A
 * demo account has no edit page: it goes back to the detail with a notice, as the API would refuse it anyway. A
 * local error or a refusal by the API comes back to the form with what was typed, an outage as a 503 notice; an id
 * that is not a UUID, or an account the API does not know, is a 404 notice. The API's answer (its body, its code)
 * never reaches the browser, and nothing about the account but its id travels in a URL. The list state the
 * administrator came from travels as {@code filterRole}, {@code q} and {@code page} ({@link ManagementUsersListState}).
 * Every response holds personal data of a third person, so none is cached.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class ManagementUserProfileController {

    static final String UPDATED_MESSAGE = "Actualizamos el nombre de la cuenta: %s.";
    static final String DEMO = "Las cuentas de demostración no admiten cambiar el nombre.";
    static final String INVALID = "Revisá los datos e intentá de nuevo.";
    static final String UNAVAILABLE = "No pudimos guardar el nombre. Probá de nuevo en unos minutos.";

    private static final String FORM_VIEW = "gestion/usuarios/editar";

    private final GetUserDetailUseCase getUserDetailUseCase;
    private final UpdateUserProfileUseCase updateUserProfileUseCase;

    @GetMapping("/gestion/usuarios/{id}/editar")
    public String form(
            @PathVariable String id,
            @RequestParam(name = "filterRole", required = false) String filterRole,
            @RequestParam(name = "q", required = false) String text,
            @RequestParam(required = false) String page,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model,
            RedirectAttributes redirectAttributes) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        ManagementUsersListState state = ManagementUsersListState.of(filterRole, text, page);
        String accountId = ManagementUserRoleController.normalizedId(id);
        String accessToken = (String) request.getAttribute(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE);
        UserDetailView user = getUserDetailUseCase.execute(accessToken, id);
        switch (user.outcome()) {
            case NOT_FOUND -> {
                return problem(model, response, state, accountId, HttpStatus.NOT_FOUND,
                        "Cuenta no encontrada", ManagementUserDetailController.NOT_FOUND, false);
            }
            case UNAVAILABLE -> {
                return problem(model, response, state, accountId, HttpStatus.SERVICE_UNAVAILABLE,
                        "Cuenta no disponible", ManagementUserDetailController.UNAVAILABLE, true);
            }
            default -> {
                // Found.
            }
        }
        if (user.demo()) {
            redirectAttributes.addFlashAttribute("profileError", DEMO);
            return "redirect:" + state.detailUrl(accountId);
        }
        model.addAttribute("form", new UpdateUserProfileForm(user.firstName(), user.lastName()));
        return formView(model, state, accountId);
    }

    @PostMapping("/gestion/usuarios/{id}/editar")
    public String update(
            @PathVariable String id,
            @Valid @ModelAttribute("form") UpdateUserProfileForm form,
            BindingResult bindingResult,
            @RequestParam(name = "filterRole", required = false) String filterRole,
            @RequestParam(name = "q", required = false) String text,
            @RequestParam(required = false) String page,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model,
            RedirectAttributes redirectAttributes) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        ManagementUsersListState state = ManagementUsersListState.of(filterRole, text, page);
        String accountId = ManagementUserRoleController.normalizedId(id);
        if (bindingResult.hasErrors()) {
            return formView(model, state, accountId);
        }
        String accessToken = (String) request.getAttribute(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE);
        UpdateUserProfileResult result = updateUserProfileUseCase.execute(
                accessToken, id, form.getFirstName(), form.getLastName());
        switch (result.outcome()) {
            case UPDATED -> {
                redirectAttributes.addFlashAttribute(
                        "profileUpdated", UPDATED_MESSAGE.formatted(result.displayName()));
                return "redirect:" + state.detailUrl(accountId);
            }
            case DEMO -> {
                redirectAttributes.addFlashAttribute("profileError", DEMO);
                return "redirect:" + state.detailUrl(accountId);
            }
            case USER_NOT_FOUND -> {
                return problem(model, response, state, accountId, HttpStatus.NOT_FOUND,
                        "Cuenta no encontrada", ManagementUserDetailController.NOT_FOUND, false);
            }
            case INVALID -> {
                model.addAttribute("formError", INVALID);
                response.setStatus(HttpStatus.BAD_REQUEST.value());
            }
            default -> {
                model.addAttribute("formError", UNAVAILABLE);
                response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
            }
        }
        return formView(model, state, accountId);
    }

    private static String formView(Model model, ManagementUsersListState state, String accountId) {
        model.addAttribute("listState", state);
        model.addAttribute("accountId", accountId);
        return FORM_VIEW;
    }

    private static String problem(
            Model model, HttpServletResponse response, ManagementUsersListState state, String accountId,
            HttpStatus status, String title, String message, boolean retry) {
        response.setStatus(status.value());
        model.addAttribute("listState", state);
        model.addAttribute("problemTitle", title);
        model.addAttribute("problemMessage", message);
        if (retry) {
            model.addAttribute("retryUrl", state.editUrl(accountId));
        }
        return "gestion/usuarios/problem";
    }
}
