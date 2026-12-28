package com.menta.android.presentation.accessqr

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.menta.android.di.IoDispatcher
import com.menta.android.domain.model.AccessCredential
import com.menta.android.domain.model.AccessQrResult
import com.menta.android.domain.model.SessionCheckInResult
import com.menta.android.domain.usecase.FindSessionCheckInUseCase
import com.menta.android.domain.usecase.IssueAccessQrUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Holds the access QR while its screen is visible. The screen calls [onVisible] / [onHidden]
 * from its lifecycle; the credential is dropped on hide and is never saved anywhere else.
 *
 * While visible it also polls the attendance history for the check-in of [sessionId] (ADR-0050,
 * point 8). When it appears the QR is replaced by [AccessQrUiState.CheckedIn] and both loops end;
 * that confirmation outlives hiding the screen, because there is nothing left to hide.
 */
@HiltViewModel(assistedFactory = AccessQrViewModel.Factory::class)
class AccessQrViewModel @AssistedInject constructor(
    @Assisted private val sessionId: String,
    @Assisted private val scheduledAt: Instant,
    private val issueAccessQr: IssueAccessQrUseCase,
    private val findSessionCheckIn: FindSessionCheckInUseCase,
    private val clock: Clock,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(sessionId: String, scheduledAt: Instant): AccessQrViewModel
    }

    private val _uiState = MutableStateFlow<AccessQrUiState>(AccessQrUiState.Loading)
    val uiState: StateFlow<AccessQrUiState> = _uiState.asStateFlow()

    private var renewal: Job? = null
    private var polling: Job? = null

    fun onVisible() {
        if (_uiState.value is AccessQrUiState.CheckedIn || renewal?.isActive == true) return
        renewal = viewModelScope.launch { renewalLoop() }
        polling = viewModelScope.launch { pollingLoop() }
    }

    fun onHidden() {
        stopLoops()
        if (_uiState.value !is AccessQrUiState.CheckedIn) _uiState.value = AccessQrUiState.Loading
    }

    private fun stopLoops() {
        renewal?.cancel()
        renewal = null
        polling?.cancel()
        polling = null
    }

    /**
     * Asks the history whether this session's check-in is recorded, until it is. A failure (offline,
     * 401, 5xx) never reaches the UI: the QR stays and the next attempt waits longer.
     */
    private suspend fun pollingLoop() {
        var failures = 0
        while (true) {
            when (val result = withContext(io) { findSessionCheckIn(sessionId, scheduledAt) }) {
                is SessionCheckInResult.Registered -> {
                    // Same (main) thread as the renewal loop: once set, no later QR can overwrite it.
                    _uiState.value = AccessQrUiState.CheckedIn(result.entry.courseName, result.entry.recordedAt)
                    stopLoops()
                    return
                }
                SessionCheckInResult.NotRegistered -> {
                    failures = 0
                    delay(POLL_INTERVAL.toMillis())
                }
                SessionCheckInResult.Unavailable -> {
                    failures++
                    delay(pollBackoff(failures).toMillis())
                }
            }
        }
    }

    /**
     * Issue, show, wait, repeat. A denial ends the loop; a transient failure keeps the current QR
     * until it expires and retries with exponential backoff, reset by the next success.
     */
    private suspend fun renewalLoop() {
        var failures = 0
        var shown: AccessCredential? = null
        while (true) {
            if (shown?.isExpiredAt(clock.instant()) == true) {
                shown = null
                _uiState.value = AccessQrUiState.Offline
            }
            when (val result = withContext(io) { issueAccessQr(sessionId) }) {
                is AccessQrResult.Issued -> {
                    failures = 0
                    shown = result.credential
                    _uiState.value = AccessQrUiState.Showing(result.credential)
                    delay(result.credential.renewalDelay(clock.instant()).toMillis())
                }
                is AccessQrResult.Denied -> {
                    _uiState.value = AccessQrUiState.Denied(result.reason)
                    polling?.cancel() // no QR on screen: nothing left to confirm
                    return
                }
                AccessQrResult.Unavailable -> {
                    failures++
                    val backoff = backoff(failures)
                    val stillValid = shown?.takeIf { !it.isExpiredAt(clock.instant()) }
                    if (stillValid == null) {
                        shown = null
                        _uiState.value = AccessQrUiState.Offline
                        delay(backoff.toMillis())
                    } else {
                        // Wake up at expiry at the latest so the stale QR is cleared on time.
                        val untilExpiry = Duration.between(clock.instant(), stillValid.expiresAt)
                        delay(minOf(backoff, untilExpiry).toMillis())
                    }
                }
            }
        }
    }

    /** 2 s, 4 s, 8 s, ... capped at [MAX_BACKOFF]. */
    private fun backoff(failures: Int): Duration {
        val exponent = (failures - 1).coerceIn(0, MAX_BACKOFF_EXPONENT)
        return minOf(INITIAL_BACKOFF.multipliedBy(1L shl exponent), MAX_BACKOFF)
    }

    /** 3 s, 6 s, 12 s, 24 s, then [MAX_POLL_BACKOFF]. */
    private fun pollBackoff(failures: Int): Duration {
        val exponent = (failures - 1).coerceIn(0, MAX_BACKOFF_EXPONENT)
        return minOf(POLL_INTERVAL.multipliedBy(1L shl exponent), MAX_POLL_BACKOFF)
    }

    private companion object {
        /** Reader beep to confirmation in at most 3 s, about 20 light requests a minute while the QR is open. */
        val POLL_INTERVAL: Duration = Duration.ofSeconds(3)
        val MAX_POLL_BACKOFF: Duration = Duration.ofSeconds(30)
        val INITIAL_BACKOFF: Duration = Duration.ofSeconds(2)
        val MAX_BACKOFF: Duration = Duration.ofSeconds(30)
        const val MAX_BACKOFF_EXPONENT = 5
    }
}
