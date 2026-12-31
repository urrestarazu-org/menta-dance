package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.usecase.CompleteLessonUseCase;
import com.menta.bff.application.usecase.SaveLessonPositionUseCase;
import com.menta.bff.infrastructure.web.dto.LessonPositionRequest;
import com.menta.bff.infrastructure.web.filter.TokenRefreshFilter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Student progress on a lesson from the lesson page (#364, US-VIRTUAL-005). Both routes need a session (they fall
 * under the security chain's authenticated default) and the CSRF token; the access token never leaves the BFF.
 *
 * <ul>
 *   <li>{@code POST /courses/{courseId}/lessons/{lessonId}/completar}: the «Marcar como completada» form. A plain
 *   form, so it works without JavaScript. Post/Redirect/Get back to the lesson with a one-time notice, success or
 *   error; the upstream answer never reaches the page.</li>
 *   <li>{@code PUT /courses/{courseId}/lessons/{lessonId}/progress}: the player's background save of its position,
 *   a JSON body {@code {"positionSeconds": n}}. It answers a bare status and never a body: {@code 204} when saved,
 *   {@code 400} for a body or id the BFF refuses, and the API's refusal folded into {@code 403}, {@code 404},
 *   {@code 422} (any other 4xx, such as a position beyond the lesson's duration) or {@code 503}. Never cached.</li>
 * </ul>
 *
 * <p>Neither route completes a lesson as a side effect of playback: only the explicit form does.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
@RequiredArgsConstructor
public class LessonProgressController {

    static final String NOTICE_ATTRIBUTE = "lessonNotice";
    static final String ERROR_ATTRIBUTE = "lessonError";
    static final String COMPLETED = "Marcaste la lección como completada.";
    static final String COMPLETION_FAILED = "No pudimos marcar la lección como completada. Intentá de nuevo.";

    private static final String LESSON_PATH = "/courses/{courseId}/lessons/{lessonId}";

    private final CompleteLessonUseCase completeLessonUseCase;
    private final SaveLessonPositionUseCase saveLessonPositionUseCase;

    /**
     * Marks the lesson as completed and goes back to it. The redirect expands the request's own path variables,
     * URL-encoded, so it always stays on this site's lesson route.
     */
    @PostMapping(LESSON_PATH + "/completar")
    public String complete(
            @PathVariable String lessonId, HttpServletRequest request, RedirectAttributes redirectAttributes) {
        return switch (completeLessonUseCase.execute(lessonId, accessToken(request))) {
            case INVALID -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            case COMPLETED -> backToLesson(redirectAttributes, NOTICE_ATTRIBUTE, COMPLETED);
            case FAILED -> backToLesson(redirectAttributes, ERROR_ATTRIBUTE, COMPLETION_FAILED);
        };
    }

    /**
     * Saves the player's position. The course id only scopes the route: the API needs the lesson alone.
     */
    @PutMapping(path = LESSON_PATH + "/progress", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> savePosition(
            @PathVariable String lessonId, @RequestBody LessonPositionRequest body, HttpServletRequest request) {
        SaveLessonPositionUseCase.Outcome outcome =
                saveLessonPositionUseCase.execute(lessonId, body.positionSeconds(), accessToken(request));
        return bare(switch (outcome) {
            case SAVED -> HttpStatus.NO_CONTENT;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case REJECTED -> HttpStatus.UNPROCESSABLE_ENTITY;
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        });
    }

    /** A body that is not the expected JSON (malformed, a non-numeric position, {@code null}) is a bare 400. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Void> unreadableBody() {
        return bare(HttpStatus.BAD_REQUEST);
    }

    private static String backToLesson(RedirectAttributes redirectAttributes, String attribute, String message) {
        redirectAttributes.addFlashAttribute(attribute, message);
        return "redirect:" + LESSON_PATH;
    }

    private static ResponseEntity<Void> bare(HttpStatus status) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).build();
    }

    private static String accessToken(HttpServletRequest request) {
        return (String) request.getAttribute(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE);
    }
}
