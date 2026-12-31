package com.menta.bff.application.port.out;

import com.menta.bff.application.dto.CourseDetail;
import com.menta.bff.application.dto.CourseProgress;
import com.menta.bff.application.dto.InProgressCourse;
import com.menta.bff.application.dto.LessonDetail;
import com.menta.bff.application.dto.LessonProgress;
import com.menta.bff.application.dto.LessonStream;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Port for communicating with the upstream catalog and virtual lesson endpoints:
 * course detail (public, never authenticated), lesson detail and lesson stream
 * (both conditionally authenticated, implemented in PR 1b). Part of Clean
 * Architecture application layer — abstracts HTTP/REST details.
 */
public interface VirtualApiClient {

    /**
     * Retrieves the public course detail projection.
     *
     * <p>Calls GET /api/v1/catalog/courses/{courseId}. Never sends an
     * {@code Authorization} header — catalog access is caller-agnostic (design D2).
     * </p>
     *
     * @param courseId course identifier
     * @return course detail (modules, lessons, stats)
     * @throws NotFoundException           if the course does not exist or is not published (404)
     * @throws ServiceUnavailableException if the upstream is unreachable (503)
     */
    CourseDetail getCourseDetail(String courseId);

    /**
     * Retrieves lesson detail, gated by subscription entitlement.
     *
     * <p>Calls GET /api/v1/virtual/lessons/{lessonId} with a conditional Bearer token:
     * present iff {@code accessToken} is non-null, omitted entirely (not blank)
     * when {@code null} (design D2).
     * </p>
     *
     * @param lessonId    lesson identifier
     * @param accessToken caller's access token, or {@code null} for an anonymous caller
     * @return lesson detail
     * @throws NotFoundException           if the lesson does not exist (404)
     * @throws ForbiddenException          if the caller lacks entitlement (403)
     * @throws ServiceUnavailableException if the upstream is unreachable (503)
     */
    LessonDetail getLesson(String lessonId, String accessToken);

    /**
     * Retrieves a signed lesson stream URL, gated by subscription entitlement.
     *
     * <p>Calls GET /api/v1/virtual/lessons/{lessonId}/stream with the same
     * conditional Bearer token rule as {@link #getLesson}. A granted lesson
     * always needs this call, free ones included — {@code videoId == null}
     * on the lesson detail does not mean no stream exists.
     * </p>
     *
     * @param lessonId    lesson identifier
     * @param accessToken caller's access token, or {@code null} for an anonymous caller
     * @return lesson stream descriptor
     * @throws NotFoundException           if the lesson does not exist (404)
     * @throws ForbiddenException          if the caller lacks entitlement (403)
     * @throws ServiceUnavailableException if the upstream is unreachable (503)
     */
    LessonStream getStream(String lessonId, String accessToken);

    /**
     * Retrieves the caller's progress on a course.
     *
     * <p>Calls GET /api/v1/virtual/courses/{courseId}/progress. Unlike
     * {@link #getLesson} and {@link #getStream}, this call has no anonymous
     * form at all: {@code accessToken} is mandatory and the
     * {@code Authorization} header is always sent (design D3). A bare {@code
     * 403} (no current entitlement) and an unmapped {@code 401} (unexpected,
     * since the call is only ever made with a token) both reuse the existing
     * exception paths — {@code 403} maps to {@link ForbiddenException} and an
     * unmapped {@code 401} falls through to a generic {@link RuntimeException} —
     * no new exception type is introduced for this call.
     * </p>
     *
     * @param courseId    course identifier
     * @param accessToken caller's access token; must not be {@code null}
     * @return the caller's progress on the course
     * @throws NullPointerException        if {@code accessToken} is {@code null}
     * @throws NotFoundException           if the course does not exist (404)
     * @throws ForbiddenException          if the caller lacks entitlement (403)
     * @throws ServiceUnavailableException if the upstream is unreachable (503)
     */
    CourseProgress getCourseProgress(String courseId, String accessToken);

    /**
     * Lists the courses the caller is in the middle of (#363).
     *
     * <p>Calls GET /api/v1/virtual/courses/me/in-progress?limit={limit}, always with the
     * {@code Authorization} header. Unlike the other calls of this port it fails closed on every
     * outcome that is not a usable 200: the dashboard only shows a notice, so no status is told
     * apart from another.
     * </p>
     *
     * @param accessToken caller's access token; must not be {@code null}
     * @param limit       most courses to return, 1 to 50
     * @return the courses, most recent activity first; empty when there is none
     * @throws ServiceUnavailableException on any non-2xx answer, an unreadable or incomplete body,
     *         a timeout or a transport error
     */
    List<InProgressCourse> listInProgressCourses(String accessToken, int limit);

    /**
     * Reads the caller's saved progress on a lesson (#364).
     *
     * <p>Calls GET /api/v1/virtual/lessons/{lessonId}/progress, always with the {@code Authorization} header. A
     * {@code 404} means there is nothing to resume and reads as an empty result, not an error.
     * </p>
     *
     * @param lessonId    lesson identifier
     * @param accessToken caller's access token; must not be {@code null}
     * @return the saved progress, or empty when the API answers {@code 404}
     * @throws ForbiddenException          if the caller lacks entitlement (403)
     * @throws RejectedException           on any other 4xx
     * @throws ServiceUnavailableException on a 5xx, an unreadable or incomplete body, a timeout or a transport error
     */
    Optional<LessonProgress> getLessonProgress(String lessonId, String accessToken);

    /**
     * Saves the caller's playback position on a lesson (#364). Never completes the lesson.
     *
     * <p>Calls PUT /api/v1/virtual/lessons/{lessonId}/progress with {@code {"positionSeconds": n}} and the
     * {@code Authorization} header. The student is the token's subject: no student id is ever sent.
     * </p>
     *
     * @param lessonId        lesson identifier
     * @param positionSeconds playback position, in seconds
     * @param accessToken     caller's access token; must not be {@code null}
     * @return the progress as saved
     * @throws NotFoundException           if the lesson does not exist (404)
     * @throws ForbiddenException          if the caller lacks entitlement (403)
     * @throws RejectedException           on any other 4xx (a position beyond the lesson's duration is a 400)
     * @throws ServiceUnavailableException on a 5xx, an unreadable or incomplete body, a timeout or a transport error
     */
    LessonProgress saveLessonProgress(String lessonId, int positionSeconds, String accessToken);

    /**
     * Marks a lesson as completed for the caller (#364). The API treats a repeat as a no-op.
     *
     * <p>Calls POST /api/v1/virtual/lessons/{lessonId}/complete, with no body and the {@code Authorization} header.
     * </p>
     *
     * @param lessonId    lesson identifier
     * @param accessToken caller's access token; must not be {@code null}
     * @return the progress after the completion
     * @throws NotFoundException           if the lesson does not exist (404)
     * @throws ForbiddenException          if the caller lacks entitlement (403)
     * @throws RejectedException           on any other 4xx
     * @throws ServiceUnavailableException on a 5xx, an unreadable or incomplete body, a timeout or a transport error
     */
    LessonProgress completeLesson(String lessonId, String accessToken);

    /**
     * Exception thrown when the upstream refuses a request with a 4xx other than {@code 403}/{@code 404} (for
     * example a {@code 400} for a position out of range, or a {@code 401}). It carries the status only, never the
     * upstream body.
     */
    class RejectedException extends RuntimeException {

        private final int status;

        public RejectedException(String message, int status) {
            super(message);
            this.status = status;
        }

        public int getStatus() {
            return status;
        }
    }

    /**
     * Exception thrown when the requested resource does not exist upstream (404).
     *
     * <p>{@code @ResponseStatus} lets an uncaught instance resolve through Spring
     * Boot's default {@code /error} → {@code error.html} path with no new
     * exception-handler class, so no upstream body or status detail ever
     * reaches the browser (spec: graceful degradation on upstream failure).
     * </p>
     */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    class NotFoundException extends RuntimeException {
        public NotFoundException(String message) {
            super(message);
        }

        public NotFoundException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Exception thrown when the upstream denies access (bare 403, body never parsed).
     */
    class ForbiddenException extends RuntimeException {
        public ForbiddenException(String message) {
            super(message);
        }

        public ForbiddenException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Exception thrown when the upstream is unavailable, optionally carrying the
     * {@code Retry-After} value in seconds when the upstream provided one.
     *
     * <p>{@code @ResponseStatus} lets an uncaught instance resolve through Spring
     * Boot's default {@code /error} → {@code error.html} path with no new
     * exception-handler class; the {@code Retry-After} hint stays internal to
     * the BFF and is never exposed to the browser.
     * </p>
     */
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    class ServiceUnavailableException extends RuntimeException {

        private final Long retryAfterSeconds;

        public ServiceUnavailableException(String message) {
            super(message);
            this.retryAfterSeconds = null;
        }

        public ServiceUnavailableException(String message, Throwable cause) {
            super(message, cause);
            this.retryAfterSeconds = null;
        }

        public ServiceUnavailableException(String message, Long retryAfterSeconds) {
            super(message);
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public Long getRetryAfterSeconds() {
            return retryAfterSeconds;
        }
    }
}
