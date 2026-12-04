package com.menta.android.domain.usecase

import com.menta.android.domain.model.AttendanceEntry
import com.menta.android.domain.model.AttendanceHistoryResult
import com.menta.android.domain.model.AttendanceOrigin
import com.menta.android.domain.model.SessionCheckInResult
import com.menta.android.domain.time.DeviceZone
import com.menta.android.testing.FakeAttendanceHistoryRepository
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class FindSessionCheckInUseCaseTest {
    private val repository = FakeAttendanceHistoryRepository()
    private var zone: ZoneId = ZoneOffset.UTC
    private val useCase = FindSessionCheckInUseCase(repository, DeviceZone { zone })

    private fun entry(sessionId: String, recordedAt: String = "2026-11-12T22:02:00Z") = AttendanceEntry(
        sessionId = sessionId,
        courseName = "Salsa",
        instructorName = "Ana",
        scheduledAt = Instant.parse("2026-11-12T22:00:00Z"),
        recordedAt = Instant.parse(recordedAt),
        origin = AttendanceOrigin.QR,
    )

    @Test
    fun the_range_is_the_local_day_of_the_session_as_utc_instants() {
        zone = ZoneId.of("America/Argentina/Buenos_Aires")

        useCase("s-1", Instant.parse("2026-11-12T22:00:00Z"))

        assertEquals(
            listOf(Instant.parse("2026-11-12T03:00:00Z") to Instant.parse("2026-11-13T03:00:00Z")),
            repository.requestedRanges,
        )
    }

    @Test
    fun a_session_after_utc_midnight_still_belongs_to_its_local_day() {
        zone = ZoneId.of("America/Argentina/Buenos_Aires")

        // 01:00Z on the 13th is 22:00 on the 12th in Buenos Aires.
        useCase("s-1", Instant.parse("2026-11-13T01:00:00Z"))

        assertEquals(
            listOf(Instant.parse("2026-11-12T03:00:00Z") to Instant.parse("2026-11-13T03:00:00Z")),
            repository.requestedRanges,
        )
    }

    @Test
    fun a_zone_ahead_of_utc_starts_the_day_on_the_previous_utc_day() {
        zone = ZoneId.of("Asia/Tokyo")

        useCase("s-1", Instant.parse("2026-11-12T22:00:00Z"))

        // 22:00Z is 07:00 on the 13th in Tokyo.
        assertEquals(
            listOf(Instant.parse("2026-11-12T15:00:00Z") to Instant.parse("2026-11-13T15:00:00Z")),
            repository.requestedRanges,
        )
    }

    @Test
    fun a_daylight_saving_day_is_not_assumed_to_last_24_hours() {
        zone = ZoneId.of("Europe/Madrid")

        useCase("s-1", Instant.parse("2026-10-25T12:00:00Z"))

        // The clocks go back on 2026-10-25: that local day lasts 25 hours.
        assertEquals(
            listOf(Instant.parse("2026-10-24T22:00:00Z") to Instant.parse("2026-10-25T23:00:00Z")),
            repository.requestedRanges,
        )
    }

    @Test
    fun the_zone_is_read_on_every_call() {
        useCase("s-1", Instant.parse("2026-11-12T22:00:00Z"))
        zone = ZoneId.of("America/Argentina/Buenos_Aires")
        useCase("s-1", Instant.parse("2026-11-12T22:00:00Z"))

        assertEquals(Instant.parse("2026-11-12T00:00:00Z"), repository.requestedRanges[0].first)
        assertEquals(Instant.parse("2026-11-12T03:00:00Z"), repository.requestedRanges[1].first)
    }

    @Test
    fun the_entry_of_the_asked_session_is_registered() {
        repository.rangeResult = AttendanceHistoryResult.Loaded(listOf(entry("other"), entry("s-1"), entry("another")))

        assertEquals(
            SessionCheckInResult.Registered(entry("s-1")),
            useCase("s-1", Instant.parse("2026-11-12T22:00:00Z")),
        )
    }

    @Test
    fun only_other_sessions_means_not_registered() {
        repository.rangeResult = AttendanceHistoryResult.Loaded(listOf(entry("other"), entry("another")))

        assertEquals(SessionCheckInResult.NotRegistered, useCase("s-1", Instant.parse("2026-11-12T22:00:00Z")))
    }

    @Test
    fun an_empty_day_means_not_registered() {
        repository.rangeResult = AttendanceHistoryResult.Loaded(emptyList())

        assertEquals(SessionCheckInResult.NotRegistered, useCase("s-1", Instant.parse("2026-11-12T22:00:00Z")))
    }

    @Test
    fun a_failed_read_is_unavailable_not_a_negative_answer() {
        repository.rangeResult = AttendanceHistoryResult.Unavailable

        assertEquals(SessionCheckInResult.Unavailable, useCase("s-1", Instant.parse("2026-11-12T22:00:00Z")))
    }
}
