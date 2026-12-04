package com.menta.android.domain.usecase

import com.menta.android.domain.model.AttendanceHistoryResult
import com.menta.android.domain.model.SessionCheckInResult
import com.menta.android.domain.repository.AttendanceHistoryRepository
import com.menta.android.domain.time.DeviceZone
import java.time.Instant
import javax.inject.Inject

/**
 * Looks up whether the student's check-in of one session is already recorded. The history is read
 * for the local day of the session in the device zone, sent as UTC instants (ADR-0048, ADR-0050).
 */
class FindSessionCheckInUseCase @Inject constructor(
    private val repository: AttendanceHistoryRepository,
    private val deviceZone: DeviceZone,
) {
    /** Blocking: call off the main thread. */
    operator fun invoke(sessionId: String, scheduledAt: Instant): SessionCheckInResult {
        val zone = deviceZone.current()
        val day = scheduledAt.atZone(zone).toLocalDate()
        val from = day.atStartOfDay(zone).toInstant()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant()
        return when (val history = repository.attendanceInRange(from, to)) {
            is AttendanceHistoryResult.Loaded ->
                history.entries.firstOrNull { it.sessionId == sessionId }
                    ?.let(SessionCheckInResult::Registered)
                    ?: SessionCheckInResult.NotRegistered
            AttendanceHistoryResult.Unavailable -> SessionCheckInResult.Unavailable
        }
    }
}
