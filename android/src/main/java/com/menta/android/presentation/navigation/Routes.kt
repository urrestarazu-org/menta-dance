package com.menta.android.presentation.navigation

import kotlinx.serialization.Serializable

@Serializable
data object Splash

@Serializable
data object Login

/** Nested graph that holds every screen reachable only with a student session. */
@Serializable
data object Authenticated

@Serializable
data object Home

@Serializable
data object MySessions

@Serializable
data object MyAttendance

/**
 * Only non-secret values travel as arguments; the credential never does. [scheduledAtEpochMillis]
 * (the session start) tells the screen which local day to read the check-in from.
 */
@Serializable
data class AccessQr(val sessionId: String, val scheduledAtEpochMillis: Long)
