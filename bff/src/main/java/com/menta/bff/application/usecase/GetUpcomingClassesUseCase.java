package com.menta.bff.application.usecase;

/**
 * Use case that lists the classes where the signed-in student holds a confirmed spot, for the
 * "Próximas clases" section of the "Mis clases" page (#366).
 *
 * <p>Unlike {@link GetAssignedSessionsUseCase}, an unavailable lookup is flagged, never read as "no classes".
 * Part of Clean Architecture application layer.
 * </p>
 */
public interface GetUpcomingClassesUseCase {

    /**
     * Lists the student's upcoming classes, soonest first.
     *
     * @param accessToken caller's access token, may be {@code null}
     * @return the section, flagged unavailable when the token is missing or the lookup fails
     */
    UpcomingClassesView execute(String accessToken);
}
