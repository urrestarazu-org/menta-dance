package com.menta.android.domain.repository

import com.menta.android.domain.model.AttendanceHistoryResult
import java.time.Instant
import java.time.YearMonth

interface AttendanceHistoryRepository {
    /** Blocking: call off the main thread. Attended classes of [month], in the server order. */
    fun monthlyAttendance(month: YearMonth): AttendanceHistoryResult

    /**
     * Blocking: call off the main thread. Attended classes that start in the half-open UTC range
     * `[from, to)` (at most 92 days, enforced by the server), in the server order.
     */
    fun attendanceInRange(from: Instant, to: Instant): AttendanceHistoryResult
}
