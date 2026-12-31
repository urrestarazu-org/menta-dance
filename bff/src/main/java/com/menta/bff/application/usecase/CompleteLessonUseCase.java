package com.menta.bff.application.usecase;

/**
 * Use case that marks a lesson as completed for the student, from the «Marcar como completada» button of the lesson
 * page (#364, US-VIRTUAL-005). It is the only way a lesson gets completed: watching the video never does it.
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface CompleteLessonUseCase {

    /**
     * Marks the lesson as completed. A lesson id that is not a UUID is refused without calling the API; a missing
     * token fails without calling it. A failure never throws: it reads as the outcome. Repeating it is harmless (the
     * API treats it as a no-op).
     *
     * @param lessonId    lesson identifier, as submitted
     * @param accessToken caller's access token
     * @return how the attempt ended
     */
    Outcome execute(String lessonId, String accessToken);

    /** How marking a lesson as completed ended. */
    enum Outcome {
        /** The API recorded the lesson as completed. */
        COMPLETED,
        /** The lesson id is not a UUID: there is no such lesson to complete. */
        INVALID,
        /** The API refused, could not be reached, or there was no token. */
        FAILED
    }
}
