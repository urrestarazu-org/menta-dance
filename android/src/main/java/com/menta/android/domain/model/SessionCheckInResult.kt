package com.menta.android.domain.model

/** What the attendance history says about one session's check-in. */
sealed interface SessionCheckInResult {
    /** The session has a check-in: [entry] carries the course and the check-in instant. */
    data class Registered(val entry: AttendanceEntry) : SessionCheckInResult

    /** The read succeeded and the session has no check-in yet (or is not in the answer). */
    data object NotRegistered : SessionCheckInResult

    /** Network, server or parsing failure: nothing can be said about the check-in, try again later. */
    data object Unavailable : SessionCheckInResult
}
