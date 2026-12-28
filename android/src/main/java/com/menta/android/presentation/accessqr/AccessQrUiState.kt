package com.menta.android.presentation.accessqr

import com.menta.android.domain.model.AccessCredential
import com.menta.android.domain.model.AccessDenial
import java.time.Instant

/** The credential lives only here. [Showing.toString] is masked because [AccessCredential.toString] is. */
sealed interface AccessQrUiState {
    data object Loading : AccessQrUiState

    data class Showing(val credential: AccessCredential) : AccessQrUiState

    /** No valid QR and the server is unreachable; retries continue while the screen is visible. */
    data object Offline : AccessQrUiState

    data class Denied(val reason: AccessDenial) : AccessQrUiState

    /** The check-in of this session is recorded: replaces the QR for good (the screen is done). */
    data class CheckedIn(val courseName: String, val checkedInAt: Instant) : AccessQrUiState
}
