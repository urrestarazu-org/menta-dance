package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.usecase.CatalogView;
import com.menta.bff.application.usecase.GetCatalogViewUseCase;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Public list of the published virtual courses (#887), the sibling of {@code /classes} for the online line of
 * business. Anonymous-reachable. Each card links to {@code /courses/{courseId}}, the course detail that
 * {@link CourseDetailController} already serves.
 *
 * <p>The page reuses the catalog use case with the fixed {@code virtual} filter: the home keeps its own
 * {@code modality} parameter (which is ignored while the temporary membership landing serves {@code /}),
 * while this route always lists virtual courses. A catalog outage degrades like {@code /classes}: the page's
 * own notice with status 503, no upstream details.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class VirtualCoursesController {

    private static final String VIRTUAL_FILTER = "virtual";

    private final GetCatalogViewUseCase getCatalogViewUseCase;

    @GetMapping("/courses")
    public String courses(Model model, HttpServletResponse response) {
        CatalogView catalog = getCatalogViewUseCase.execute(VIRTUAL_FILTER);
        if (catalog.unavailable()) {
            response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        }
        model.addAttribute("catalog", catalog);
        return "virtual-courses";
    }
}
