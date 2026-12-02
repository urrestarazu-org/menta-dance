package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.dto.ManagedCoursePricing;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.PricingManagementException;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.PricingManagementException.Code;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.ServiceUnavailableException;
import com.menta.bff.application.usecase.CoursePricingView;
import com.menta.bff.application.usecase.GetCoursePricingViewUseCase;
import com.menta.bff.application.usecase.UpdateCoursePricingUseCase;
import com.menta.bff.infrastructure.web.dto.CoursePricingForm;
import com.menta.bff.infrastructure.web.filter.TokenRefreshFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * The pricing of a physical course (#369): {@code GET /gestion/cursos-presenciales/{courseId}/precio} shows the
 * published price (or that there is none yet) with the form that publishes a new one, and {@code POST} on the
 * same path publishes it. Access is restricted to {@code ADMIN} and {@code INSTRUCTOR} by the
 * {@code /gestion/cursos-presenciales/**} rule of {@code BffSecurityConfig}; the APIs make the real decision with
 * the session's access token and scope an instructor to their own courses.
 *
 * <p>A successful publication is Post/Redirect/Get to the same page with a flash confirmation; nothing travels in
 * the redirect URL but the course's id, taken from the API's answer. A refusal of the API is worded here from its
 * code: a field error when it names a field, a notice page for a course that is not found or not owned, a general
 * error otherwise. The API's body never reaches the browser. Pages are never cached.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Slf4j
@Controller
@RequiredArgsConstructor
public class ManagementCoursePricingController {

    static final String SAVED_MESSAGE = "Guardamos el precio del curso.";
    static final String INVALID = "Revisá los datos e intentá de nuevo.";
    static final String UNAVAILABLE = "No pudimos guardar el precio. Intentá de nuevo en unos minutos.";
    static final String INVALID_SURCHARGE = "El recargo por clase individual debe ser mayor a cero.";
    static final String NOT_FOUND = "No encontramos ese curso.";
    static final String NOT_OWNED = "No tenés permiso para gestionar el precio de este curso.";
    static final String LOAD_FAILED =
            "No pudimos cargar el precio del curso en este momento. Intentá nuevamente en unos minutos.";

    private static final String BASE = "/gestion/cursos-presenciales";
    private static final String PRICING = BASE + "/{courseId}/precio";
    private static final String PAGE_VIEW = "gestion/cursos/precio";
    private static final String PROBLEM_VIEW = "gestion/cursos/problem";

    private final GetCoursePricingViewUseCase getCoursePricingViewUseCase;
    private final UpdateCoursePricingUseCase updateCoursePricingUseCase;

    // ---- read ----

    @GetMapping(PRICING)
    public String show(
            @PathVariable String courseId, HttpServletRequest request, HttpServletResponse response, Model model) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return page(courseId, accessToken(request), model, response);
    }

    // ---- publish ----

    @PostMapping(PRICING)
    public String publish(
            @PathVariable String courseId,
            @Valid @ModelAttribute("form") CoursePricingForm form,
            BindingResult bindingResult,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model,
            RedirectAttributes redirectAttributes) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        String accessToken = accessToken(request);
        if (bindingResult.hasErrors()) {
            return page(courseId, accessToken, model, response);
        }
        ManagedCoursePricing published;
        try {
            published = updateCoursePricingUseCase.execute(accessToken, courseId, form.toChange());
        } catch (PricingManagementException e) {
            return reportRefusal(e.getCode(), courseId, accessToken, bindingResult, model, response);
        } catch (ServiceUnavailableException e) {
            log.warn("Pricing publication unavailable: {}", e.getMessage());
            return reportFormError(UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE, courseId, accessToken, model,
                    response);
        }
        redirectAttributes.addFlashAttribute("pricingSaved", SAVED_MESSAGE);
        return "redirect:" + BASE + "/" + published.courseId() + "/precio";
    }

    // ---- helpers ----

    private static String accessToken(HttpServletRequest request) {
        return (String) request.getAttribute(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE);
    }

    /**
     * Fills the model of the pricing page: the course with its current pricing and the form (an empty or prefilled
     * one where the request brought none). When it cannot, fills the notice page and its status.
     */
    private String page(String courseId, String accessToken, Model model, HttpServletResponse response) {
        try {
            CoursePricingView pricing = getCoursePricingViewUseCase.execute(accessToken, courseId);
            model.addAttribute("pricing", pricing);
            if (!model.containsAttribute("form")) {
                model.addAttribute("form", CoursePricingForm.from(pricing));
            }
            return PAGE_VIEW;
        } catch (PricingManagementException e) {
            return problemOf(e.getCode(), model, response);
        } catch (ServiceUnavailableException e) {
            log.warn("Course pricing unavailable, rendering the notice: {}", e.getMessage());
            return problemOf(null, model, response);
        }
    }

    /** The notice page for a course whose pricing cannot be shown. */
    private static String problemOf(Code code, Model model, HttpServletResponse response) {
        if (code == Code.COURSE_NOT_OWNED) {
            problem(model, response, HttpStatus.FORBIDDEN, "Sin permiso", NOT_OWNED);
        } else if (code == Code.COURSE_NOT_FOUND) {
            problem(model, response, HttpStatus.NOT_FOUND, "Curso no encontrado", NOT_FOUND);
        } else {
            problem(model, response, HttpStatus.SERVICE_UNAVAILABLE, "Precio del curso", LOAD_FAILED);
        }
        return PROBLEM_VIEW;
    }

    private static void problem(
            Model model, HttpServletResponse response, HttpStatus status, String title, String message) {
        response.setStatus(status.value());
        model.addAttribute("problemTitle", title);
        model.addAttribute("problemMessage", message);
    }

    /** Words a refusal of the API to a publication by its code. Returns the view to render. */
    private String reportRefusal(Code code, String courseId, String accessToken, BindingResult bindingResult,
            Model model, HttpServletResponse response) {
        switch (code) {
            case INVALID_SURCHARGE -> {
                bindingResult.rejectValue("individualSurchargePercent", "surcharge.invalid", INVALID_SURCHARGE);
                String view = page(courseId, accessToken, model, response);
                if (PAGE_VIEW.equals(view)) {
                    response.setStatus(HttpStatus.UNPROCESSABLE_ENTITY.value());
                }
                return view;
            }
            case INVALID_REQUEST -> {
                return reportFormError(INVALID, HttpStatus.BAD_REQUEST, courseId, accessToken, model, response);
            }
            default -> {
                return problemOf(code, model, response);
            }
        }
    }

    /** Re-renders the page with a general error above the form. */
    private String reportFormError(String message, HttpStatus status, String courseId, String accessToken,
            Model model, HttpServletResponse response) {
        model.addAttribute("formError", message);
        String view = page(courseId, accessToken, model, response);
        if (PAGE_VIEW.equals(view)) {
            response.setStatus(status.value());
        }
        return view;
    }
}
