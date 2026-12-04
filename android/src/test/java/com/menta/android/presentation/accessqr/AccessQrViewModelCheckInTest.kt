package com.menta.android.presentation.accessqr

import androidx.lifecycle.viewModelScope
import com.menta.android.domain.model.AccessCredential
import com.menta.android.domain.model.AccessDenial
import com.menta.android.domain.model.AccessQrResult
import com.menta.android.domain.model.AttendanceEntry
import com.menta.android.domain.model.AttendanceHistoryResult
import com.menta.android.domain.model.AttendanceOrigin
import com.menta.android.domain.time.DeviceZone
import com.menta.android.domain.usecase.FindSessionCheckInUseCase
import com.menta.android.domain.usecase.IssueAccessQrUseCase
import com.menta.android.testing.FakeAttendanceHistoryRepository
import com.menta.android.testing.FakePhysicalSessionsRepository
import com.menta.android.testing.MainDispatcherRule
import com.menta.android.testing.TestClock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The check-in confirmation of [AccessQrViewModel]: polling, confirmation, and what stops them. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccessQrViewModelCheckInTest {
    @get:Rule val mainRule = MainDispatcherRule()

    private val sessions = FakePhysicalSessionsRepository()
    private val history = FakeAttendanceHistoryRepository()
    private val clock = TestClock(mainRule.dispatcher.scheduler)
    private val zone = ZoneId.of("America/Argentina/Buenos_Aires")
    private val scheduledAt = Instant.parse("2026-10-05T18:00:00Z")
    private val viewModel = AccessQrViewModel(
        "s-1",
        scheduledAt,
        IssueAccessQrUseCase(sessions),
        FindSessionCheckInUseCase(history, DeviceZone { zone }),
        clock,
        mainRule.dispatcher,
    )

    private val qr = AccessCredential("qr:1", clock.origin.plusSeconds(3_600), 600)
    private val checkedInAt = Instant.parse("2026-10-05T18:02:00Z")

    private fun entry(sessionId: String, course: String = "Salsa") = AttendanceEntry(
        sessionId = sessionId,
        courseName = course,
        instructorName = "Ana",
        scheduledAt = scheduledAt,
        recordedAt = checkedInAt,
        origin = AttendanceOrigin.QR,
    )

    private fun loaded(vararg entries: AttendanceEntry) = AttendanceHistoryResult.Loaded(entries.toList())

    private fun TestScope.advanceToSecond(seconds: Long) {
        advanceTimeBy(seconds * 1000 - currentTime)
        runCurrent()
    }

    /** The loops never end by themselves, so every test must leave the screen hidden. */
    private fun vmTest(body: suspend TestScope.() -> Unit) = runTest {
        sessions.accessQrResult = AccessQrResult.Issued(qr)
        try {
            body()
        } finally {
            viewModel.onHidden()
        }
    }

    @Test
    fun the_screen_polls_the_local_day_of_the_session_as_soon_as_it_is_visible() = vmTest {
        viewModel.onVisible()
        runCurrent()

        // 18:00Z on 2026-10-05 is 15:00 in Buenos Aires: that local day is 03:00Z to 03:00Z.
        assertEquals(
            listOf(Instant.parse("2026-10-05T03:00:00Z") to Instant.parse("2026-10-06T03:00:00Z")),
            history.requestedRanges,
        )
    }

    @Test
    fun polling_repeats_every_3_seconds_while_nothing_is_registered_and_the_qr_stays() = vmTest {
        viewModel.onVisible()
        advanceToSecond(2)
        assertEquals(1, history.rangeCalls)
        advanceToSecond(3)
        assertEquals(2, history.rangeCalls)
        advanceToSecond(8)
        assertEquals(3, history.rangeCalls)
        advanceToSecond(9)
        assertEquals(4, history.rangeCalls)
        assertEquals(AccessQrUiState.Showing(qr), viewModel.uiState.value)
    }

    @Test
    fun the_shown_session_with_a_check_in_replaces_the_qr_with_the_confirmation() = vmTest {
        history.rangeScript += loaded()
        history.rangeScript += loaded(entry("s-1", "Salsa"))
        viewModel.onVisible()
        advanceToSecond(0)
        assertEquals(AccessQrUiState.Showing(qr), viewModel.uiState.value)

        advanceToSecond(3)

        assertEquals(AccessQrUiState.CheckedIn("Salsa", checkedInAt), viewModel.uiState.value)
    }

    @Test
    fun a_check_in_registered_before_opening_the_screen_is_confirmed_at_once() = vmTest {
        history.rangeResult = loaded(entry("s-1"))

        viewModel.onVisible()
        runCurrent()

        assertEquals(AccessQrUiState.CheckedIn("Salsa", checkedInAt), viewModel.uiState.value)
    }

    @Test
    fun a_check_in_is_confirmed_even_while_the_qr_is_still_loading_or_offline() = vmTest {
        sessions.accessQrResult = AccessQrResult.Unavailable
        history.rangeScript += loaded()
        history.rangeScript += loaded(entry("s-1"))
        viewModel.onVisible()
        runCurrent()
        assertEquals(AccessQrUiState.Offline, viewModel.uiState.value)

        advanceToSecond(3)

        assertEquals(AccessQrUiState.CheckedIn("Salsa", checkedInAt), viewModel.uiState.value)
    }

    @Test
    fun a_different_session_does_not_confirm_and_polling_goes_on() = vmTest {
        history.rangeResult = loaded(entry("another"), entry("s-10"))

        viewModel.onVisible()
        advanceToSecond(9)

        assertEquals(AccessQrUiState.Showing(qr), viewModel.uiState.value)
        assertEquals(4, history.rangeCalls)
    }

    @Test
    fun a_failed_poll_keeps_the_qr_and_retries_with_a_doubling_wait_capped_at_30_seconds() = vmTest {
        history.rangeResult = AttendanceHistoryResult.Unavailable
        viewModel.onVisible()
        runCurrent()
        assertEquals(AccessQrUiState.Showing(qr), viewModel.uiState.value)

        // Call n happens after the sum of the previous waits: 3, 6, 12, 24, then 30 s each.
        val callTimes = listOf(0L, 3L, 9L, 21L, 45L, 75L, 105L)
        callTimes.forEachIndexed { index, second ->
            if (second > 0) {
                advanceToSecond(second - 1)
                assertEquals("before second $second", index, history.rangeCalls)
            }
            advanceToSecond(second)
            assertEquals("at second $second", index + 1, history.rangeCalls)
            assertEquals(AccessQrUiState.Showing(qr), viewModel.uiState.value)
        }
    }

    @Test
    fun a_successful_poll_resets_the_wait_to_3_seconds() = vmTest {
        history.rangeScript += AttendanceHistoryResult.Unavailable
        history.rangeScript += AttendanceHistoryResult.Unavailable
        history.rangeScript += loaded()
        viewModel.onVisible()
        advanceToSecond(9)
        assertEquals(3, history.rangeCalls)

        // The call at 9 s succeeded (nothing registered yet), so the next one is 3 s later, not 12 s.
        advanceToSecond(11)
        assertEquals(3, history.rangeCalls)
        advanceToSecond(12)
        assertEquals(4, history.rangeCalls)
    }

    @Test
    fun a_failing_poll_never_touches_the_qr_renewal() = vmTest {
        history.rangeResult = AttendanceHistoryResult.Unavailable
        sessions.accessQrScript += AccessQrResult.Issued(AccessCredential("qr:1", clock.origin.plusSeconds(3_600), 30))
        sessions.accessQrScript += AccessQrResult.Issued(AccessCredential("qr:2", clock.origin.plusSeconds(3_600), 30))
        viewModel.onVisible()

        advanceToSecond(30)

        assertEquals(2, sessions.accessQrCalls)
        assertEquals(
            AccessQrUiState.Showing(AccessCredential("qr:2", clock.origin.plusSeconds(3_600), 30)),
            viewModel.uiState.value,
        )
    }

    @Test
    fun polling_stops_once_the_check_in_is_confirmed() = vmTest {
        history.rangeResult = loaded(entry("s-1"))
        viewModel.onVisible()
        runCurrent()
        assertEquals(1, history.rangeCalls)

        advanceToSecond(600)

        assertEquals(1, history.rangeCalls)
    }

    @Test
    fun the_qr_is_no_longer_renewed_after_the_confirmation() = vmTest {
        sessions.accessQrResult = AccessQrResult.Issued(AccessCredential("qr:1", clock.origin.plusSeconds(3_600), 30))
        history.rangeScript += loaded()
        history.rangeScript += loaded(entry("s-1"))
        viewModel.onVisible()
        advanceToSecond(3)
        assertEquals(1, sessions.accessQrCalls)

        advanceToSecond(600)

        assertEquals(1, sessions.accessQrCalls)
        assertTrue(viewModel.uiState.value is AccessQrUiState.CheckedIn)
    }

    @Test
    fun hiding_the_screen_stops_polling() = vmTest {
        viewModel.onVisible()
        advanceToSecond(3)
        assertEquals(2, history.rangeCalls)

        viewModel.onHidden()
        advanceToSecond(600)

        assertEquals(2, history.rangeCalls)
    }

    @Test
    fun showing_the_screen_again_restarts_polling() = vmTest {
        viewModel.onVisible()
        runCurrent()
        viewModel.onHidden()

        viewModel.onVisible()
        runCurrent()

        assertEquals(2, history.rangeCalls)
    }

    @Test
    fun becoming_visible_twice_does_not_start_two_polling_loops() = vmTest {
        viewModel.onVisible()
        viewModel.onVisible()
        advanceToSecond(3)

        assertEquals(2, history.rangeCalls)
    }

    @Test
    fun cancelling_the_view_model_scope_stops_polling() = vmTest {
        viewModel.onVisible()
        runCurrent()
        assertEquals(1, history.rangeCalls)

        viewModel.viewModelScope.cancel()
        advanceToSecond(600)

        assertEquals(1, history.rangeCalls)
        assertEquals(1, sessions.accessQrCalls)
    }

    @Test
    fun the_confirmation_survives_the_screen_being_stopped_and_started_again() = vmTest {
        history.rangeResult = loaded(entry("s-1"))
        viewModel.onVisible()
        runCurrent()

        viewModel.onHidden()
        assertEquals(AccessQrUiState.CheckedIn("Salsa", checkedInAt), viewModel.uiState.value)
        viewModel.onVisible()
        advanceToSecond(600)

        assertEquals(AccessQrUiState.CheckedIn("Salsa", checkedInAt), viewModel.uiState.value)
        assertEquals(1, history.rangeCalls)
        assertEquals(1, sessions.accessQrCalls)
    }

    @Test
    fun a_denied_qr_ends_polling_too() = vmTest {
        sessions.accessQrResult = AccessQrResult.Denied(AccessDenial.OUTSIDE_CHECK_IN_WINDOW)

        viewModel.onVisible()
        advanceToSecond(600)

        assertEquals(AccessQrUiState.Denied(AccessDenial.OUTSIDE_CHECK_IN_WINDOW), viewModel.uiState.value)
        assertTrue("at most the first poll ran", history.rangeCalls <= 1)
    }
}
