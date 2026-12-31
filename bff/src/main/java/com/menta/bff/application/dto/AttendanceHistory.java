package com.menta.bff.application.dto;

import java.util.List;

/**
 * The signed-in student's attendance in one range (#366), as {@code GET /api/v1/physical/attendance/me} returns it
 * with {@code includeAbsent=false}: only attended sessions.
 *
 * @param attended total of attended sessions in the range
 * @param records  the attended sessions, in upstream order
 */
public record AttendanceHistory(int attended, List<AttendanceRecord> records) {

    /** Defensive copy, so the result cannot change after it is built. */
    public AttendanceHistory {
        records = List.copyOf(records);
    }
}
