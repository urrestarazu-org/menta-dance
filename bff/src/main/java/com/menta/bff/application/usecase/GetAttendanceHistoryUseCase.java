package com.menta.bff.application.usecase;

/**
 * Use case that lists the classes the signed-in student attended in one month, for the
 * "Historial de asistencia" section of the "Mis clases" page (#366, US-PHYSICAL-002).
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface GetAttendanceHistoryUseCase {

    /**
     * Lists the student's attendance in the requested month of the academy's calendar.
     *
     * @param accessToken    caller's access token, may be {@code null}
     * @param requestedMonth month as {@code yyyy-MM}, may be {@code null}; one that cannot be read, is in the future
     *                       or is older than the months the selector offers falls back to the current month
     * @return the section, flagged unavailable when the token is missing or the lookup fails
     */
    AttendanceHistoryView execute(String accessToken, String requestedMonth);
}
