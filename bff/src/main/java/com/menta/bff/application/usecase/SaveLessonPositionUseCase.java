package com.menta.bff.application.usecase;

/**
 * Use case that saves the student's playback position on a lesson, called by the lesson player in the background
 * (#364, US-VIRTUAL-005). It never completes the lesson: only the student's explicit action does.
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface SaveLessonPositionUseCase {

    /** Largest position accepted before calling the API: 24 hours, far beyond any lesson. */
    int MAX_POSITION_SECONDS = 24 * 60 * 60;

    /**
     * Saves the position. A missing access token, a lesson id that is not a UUID or a position outside
     * {@code 0..}{@link #MAX_POSITION_SECONDS} is refused without calling the API. A failure never throws: it
     * reads as the outcome that names it. The API still checks the position against the lesson's duration.
     *
     * @param lessonId        lesson identifier, as submitted
     * @param positionSeconds playback position in seconds, as submitted; may be {@code null}
     * @param accessToken     caller's access token
     * @return how the attempt ended
     */
    Outcome execute(String lessonId, Integer positionSeconds, String accessToken);

    /** How saving a position ended. */
    enum Outcome {
        /** The API saved the position. */
        SAVED,
        /** Refused by the BFF before calling the API (shape of the id or the position, missing token). */
        INVALID,
        /** The API does not know the lesson. */
        NOT_FOUND,
        /** The API denied access to the lesson. */
        FORBIDDEN,
        /** The API refused the request (for example a position beyond the lesson's duration). */
        REJECTED,
        /** The API could not be reached or answered with an error. */
        UNAVAILABLE
    }
}
