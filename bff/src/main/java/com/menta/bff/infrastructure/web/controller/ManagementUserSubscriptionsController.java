package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.usecase.AssignTrialResult;
import com.menta.bff.application.usecase.AssignTrialSubscriptionUseCase;
import com.menta.bff.application.usecase.CancelUserSubscriptionResult;
import com.menta.bff.application.usecase.CancelUserSubscriptionUseCase;
import com.menta.bff.application.usecase.GetUserDetailUseCase;
import com.menta.bff.application.usecase.GetUserSubscriptionsUseCase;
import com.menta.bff.application.usecase.ListTrialPlansUseCase;
import com.menta.bff.application.usecase.UserDetailView;
import com.menta.bff.application.usecase.UserSubscriptionLookup;
import com.menta.bff.infrastructure.web.dto.AssignTrialForm;
import com.menta.bff.infrastructure.web.dto.CancelUserSubscriptionForm;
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
 * The administrator's subscription actions on an account (#371), reached from the «Suscripciones» section of its
 * detail page: granting a trial ({@code GET} and {@code POST /gestion/usuarios/{id}/suscripciones/prueba}) and
 * cancelling an active subscription ({@code GET} and
 * {@code POST /gestion/usuarios/{id}/suscripciones/{subscriptionId}/anular}, a confirmation page with a mandatory
 * reason). Access is restricted to {@code ADMIN} in {@code BffSecurityConfig}; the Billing API makes the real
 * decision with the session's access token.
 *
 * <p>A success is Post/Redirect/Get to the detail page with a flash confirmation. A local error or a refusal the form
 * can explain comes back to the form with what was typed; a subscription that is no longer active goes back to the
 * detail with a notice. An account id that is not a UUID, or an account the Auth API does not know, is a 404 notice;
 * an outage while reading is a 503 notice with a retry link. The API's answer (its body, its code) never reaches the
 * browser, and the reason is never logged. The list state the administrator came from travels as
 * {@code filterRole}, {@code q} and {@code page}. Every response holds data of a third person, so none is cached.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class ManagementUserSubscriptionsController {

    static final String ASSIGNED_MESSAGE = "Asignamos una suscripción de prueba hasta el %s.";
    static final String CANCELLED_MESSAGE = "Anulamos la suscripción. La persona conserva el acceso hasta el %s.";
    static final String PLAN_NOT_AVAILABLE = "El plan elegido ya no está disponible. Elegí otro.";
    static final String ALREADY_ACTIVE = "La cuenta ya tiene una suscripción vigente. Podés asignar otra prueba "
            + "cuando esa venza o la anules.";
    static final String ASSIGN_CONFLICT = "Las suscripciones de la cuenta cambiaron mientras asignábamos la prueba. "
            + "Revisá el detalle y probá de nuevo.";
    static final String INVALID = "Revisá los datos e intentá de nuevo.";
    static final String ASSIGN_UNAVAILABLE = "No pudimos asignar la suscripción. Probá de nuevo en unos minutos.";
    static final String NOT_CANCELLABLE = "Esa suscripción ya no está activa, así que no se puede anular.";
    static final String CANCEL_CONFLICT =
            "La suscripción cambió mientras la anulábamos. Revisá su estado y probá de nuevo.";
    static final String CANCEL_UNAVAILABLE = "No pudimos anular la suscripción. Probá de nuevo en unos minutos.";
    static final String SUBSCRIPTION_NOT_FOUND = "No encontramos esa suscripción en la cuenta.";
    static final String SUBSCRIPTION_UNAVAILABLE =
            "No pudimos cargar la suscripción en este momento. Probá de nuevo en unos minutos.";

    private static final String TRIAL_PATH = "/gestion/usuarios/{id}/suscripciones/prueba";
    private static final String CANCEL_PATH = "/gestion/usuarios/{id}/suscripciones/{subscriptionId}/anular";
    private static final String TRIAL_VIEW = "gestion/usuarios/suscripcion-prueba";
    private static final String CANCEL_VIEW = "gestion/usuarios/suscripcion-anular";
    private static final String PROBLEM_VIEW = "gestion/usuarios/problem";
    private static final String SAVED = "subscriptionSaved";
    private static final String ERROR = "subscriptionError";

    private final GetUserDetailUseCase getUserDetailUseCase;
    private final ListTrialPlansUseCase listTrialPlansUseCase;
    private final AssignTrialSubscriptionUseCase assignTrialSubscriptionUseCase;
    private final GetUserSubscriptionsUseCase getUserSubscriptionsUseCase;
    private final CancelUserSubscriptionUseCase cancelUserSubscriptionUseCase;

    @GetMapping(TRIAL_PATH)
    public String trialForm(
            @PathVariable String id,
            @RequestParam(name = "filterRole", required = false) String filterRole,
            @RequestParam(name = "q", required = false) String text,
            @RequestParam(required = false) String page,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        model.addAttribute("form", new AssignTrialForm());
        return trialView(id, ManagementUsersListState.of(filterRole, text, page), request, response, model);
    }

    @PostMapping(TRIAL_PATH)
    public String assignTrial(
            @PathVariable String id,
            @Valid @ModelAttribute("form") AssignTrialForm form,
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
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            return trialView(id, state, request, response, model);
        }
        AssignTrialResult result = assignTrialSubscriptionUseCase.execute(accessToken(request), id, form.getPlanId(),
                form.daysValue(), form.getReason());
        switch (result.outcome()) {
            case ASSIGNED -> {
                redirectAttributes.addFlashAttribute(SAVED, ASSIGNED_MESSAGE.formatted(result.endLabel()));
                return "redirect:" + state.detailUrl(accountId);
            }
            case USER_NOT_FOUND -> {
                return accountProblem(model, response, state, HttpStatus.NOT_FOUND, null);
            }
            case DURATION_OUT_OF_RANGE -> {
                bindingResult.rejectValue("days", "range", AssignTrialSubscriptionUseCase.TRIAL_DAYS_MESSAGE);
                response.setStatus(HttpStatus.UNPROCESSABLE_ENTITY.value());
            }
            case PLAN_NOT_AVAILABLE -> formError(model, response, HttpStatus.UNPROCESSABLE_ENTITY, PLAN_NOT_AVAILABLE);
            case ALREADY_ACTIVE -> formError(model, response, HttpStatus.CONFLICT, ALREADY_ACTIVE);
            case CONFLICT -> formError(model, response, HttpStatus.CONFLICT, ASSIGN_CONFLICT);
            case INVALID -> formError(model, response, HttpStatus.BAD_REQUEST, INVALID);
            default -> formError(model, response, HttpStatus.SERVICE_UNAVAILABLE, ASSIGN_UNAVAILABLE);
        }
        return trialView(id, state, request, response, model);
    }

    @GetMapping(CANCEL_PATH)
    public String cancelForm(
            @PathVariable String id,
            @PathVariable String subscriptionId,
            @RequestParam(name = "filterRole", required = false) String filterRole,
            @RequestParam(name = "q", required = false) String text,
            @RequestParam(required = false) String page,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model,
            RedirectAttributes redirectAttributes) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        model.addAttribute("form", new CancelUserSubscriptionForm());
        return cancelView(id, subscriptionId, ManagementUsersListState.of(filterRole, text, page), request, response,
                model, redirectAttributes);
    }

    @PostMapping(CANCEL_PATH)
    public String cancel(
            @PathVariable String id,
            @PathVariable String subscriptionId,
            @Valid @ModelAttribute("form") CancelUserSubscriptionForm form,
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
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            return cancelView(id, subscriptionId, state, request, response, model, redirectAttributes);
        }
        CancelUserSubscriptionResult result = cancelUserSubscriptionUseCase.execute(
                accessToken(request), id, subscriptionId, form.getReason());
        switch (result.outcome()) {
            case CANCELLED -> redirectAttributes.addFlashAttribute(
                    SAVED, CANCELLED_MESSAGE.formatted(result.accessEndsLabel()));
            case NOT_CANCELLABLE -> redirectAttributes.addFlashAttribute(ERROR, NOT_CANCELLABLE);
            case CONFLICT -> redirectAttributes.addFlashAttribute(ERROR, CANCEL_CONFLICT);
            case INVALID -> {
                formError(model, response, HttpStatus.BAD_REQUEST, INVALID);
                return cancelView(id, subscriptionId, state, request, response, model, redirectAttributes);
            }
            default -> {
                formError(model, response, HttpStatus.SERVICE_UNAVAILABLE, CANCEL_UNAVAILABLE);
                return cancelView(id, subscriptionId, state, request, response, model, redirectAttributes);
            }
        }
        return "redirect:" + state.detailUrl(accountId);
    }

    /** The trial form: the account must exist; the plans are offered only when the catalog can be read. */
    private String trialView(String id, ManagementUsersListState state, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        String accountId = ManagementUserRoleController.normalizedId(id);
        UserDetailView user = getUserDetailUseCase.execute(accessToken(request), id);
        switch (user.outcome()) {
            case NOT_FOUND -> {
                return accountProblem(model, response, state, HttpStatus.NOT_FOUND, null);
            }
            case UNAVAILABLE -> {
                return accountProblem(model, response, state, HttpStatus.SERVICE_UNAVAILABLE,
                        state.trialUrl(accountId));
            }
            default -> {
                // Found.
            }
        }
        model.addAttribute("user", user);
        model.addAttribute("plans", listTrialPlansUseCase.execute());
        model.addAttribute("maxTrialDays", AssignTrialSubscriptionUseCase.MAX_TRIAL_DAYS);
        model.addAttribute("reasonMaxLength", AssignTrialSubscriptionUseCase.REASON_MAX_LENGTH);
        model.addAttribute("listState", state);
        model.addAttribute("accountId", accountId);
        return TRIAL_VIEW;
    }

    /** The confirmation page: only for an active subscription of that account. */
    private String cancelView(String id, String subscriptionId, ManagementUsersListState state,
            HttpServletRequest request, HttpServletResponse response, Model model,
            RedirectAttributes redirectAttributes) {
        String accountId = ManagementUserRoleController.normalizedId(id);
        UserSubscriptionLookup lookup = getUserSubscriptionsUseCase.find(accessToken(request), id, subscriptionId);
        model.addAttribute("listState", state);
        switch (lookup.outcome()) {
            case FOUND -> {
                model.addAttribute("subscription", lookup.row());
                model.addAttribute("accountId", accountId);
                model.addAttribute("reasonMaxLength", AssignTrialSubscriptionUseCase.REASON_MAX_LENGTH);
                return CANCEL_VIEW;
            }
            case NOT_CANCELLABLE -> {
                redirectAttributes.addFlashAttribute(ERROR, NOT_CANCELLABLE);
                return "redirect:" + state.detailUrl(accountId);
            }
            case NOT_FOUND -> {
                return problem(model, response, HttpStatus.NOT_FOUND, "Suscripción no encontrada",
                        SUBSCRIPTION_NOT_FOUND, null);
            }
            default -> {
                return problem(model, response, HttpStatus.SERVICE_UNAVAILABLE, "Suscripción no disponible",
                        SUBSCRIPTION_UNAVAILABLE, state.cancelSubscriptionUrl(accountId,
                                ManagementUserRoleController.normalizedId(subscriptionId)));
            }
        }
    }

    private static void formError(Model model, HttpServletResponse response, HttpStatus status, String message) {
        model.addAttribute("formError", message);
        response.setStatus(status.value());
    }

    private static String accountProblem(Model model, HttpServletResponse response, ManagementUsersListState state,
            HttpStatus status, String retryUrl) {
        model.addAttribute("listState", state);
        return status == HttpStatus.NOT_FOUND
                ? problem(model, response, status, "Cuenta no encontrada", ManagementUserDetailController.NOT_FOUND,
                        null)
                : problem(model, response, status, "Cuenta no disponible", ManagementUserDetailController.UNAVAILABLE,
                        retryUrl);
    }

    private static String problem(Model model, HttpServletResponse response, HttpStatus status, String title,
            String message, String retryUrl) {
        response.setStatus(status.value());
        model.addAttribute("problemTitle", title);
        model.addAttribute("problemMessage", message);
        if (retryUrl != null) {
            model.addAttribute("retryUrl", retryUrl);
        }
        return PROBLEM_VIEW;
    }

    private static String accessToken(HttpServletRequest request) {
        return (String) request.getAttribute(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE);
    }
}
