package com.menta.bff.application.dto;

import java.time.Instant;

/**
 * One attended session of the signed-in student (#366), trimmed from the upstream
 * {@code GET /api/v1/physical/attendance/me} item to what the "Mis clases" page shows.
 *
 * @param scheduledAt start of the session
 * @param courseName  name of the class, may be {@code null}
 * @param kind        how the check-in was made, {@code null} when upstream did not say or sent an unknown value
 */
public record AttendanceRecord(Instant scheduledAt, String courseName, AttendanceCheckInKind kind) {
}
