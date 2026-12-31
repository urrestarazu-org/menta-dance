package com.menta.bff.application.port.out;

import com.menta.bff.application.dto.AttendanceHistory;
import java.time.Instant;

/**
 * Port for the signed-in student's own attendance history (#366, US-PHYSICAL-002), shown on the
 * "Mis clases" page.
 *
 * <p>The student is always the owner of the access token: the call never carries a {@code studentId}.
 * The token only ever travels in the {@code Authorization} header: it is never logged nor put in an
 * exception message.
 * </p>
 */
public interface PhysicalAttendanceApiClient {

    /**
     * Lists the sessions the caller attended ({@code GET /api/v1/physical/attendance/me}, with
     * {@code includeAbsent=false}) whose start falls in the half-open range {@code [from, to)}. The caller
     * chooses the range as UTC instants (ADR-0048); upstream rejects a range with {@code from} not before
     * {@code to} or longer than 92 days. Items without a start are skipped.
     *
     * @param accessToken caller's access token
     * @param from        start of the range, inclusive
     * @param to          end of the range, exclusive
     * @return the attended total and sessions, possibly empty
     * @throws ServiceUnavailableException for any failure: timeout, transport error, 400, 401, 403, 404,
     *         5xx or an unusable body
     */
    AttendanceHistory findMyAttendance(String accessToken, Instant from, Instant to);

    /** The student's attendance could not be obtained. Its message is for logs only. */
    class ServiceUnavailableException extends RuntimeException {
        public ServiceUnavailableException(String message) {
            super(message);
        }

        public ServiceUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
