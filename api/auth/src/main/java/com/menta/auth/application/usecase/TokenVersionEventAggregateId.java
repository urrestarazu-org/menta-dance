package com.menta.auth.application.usecase;

import com.menta.auth.domain.model.User;

/**
 * Builds the outbox {@code aggregate_id} of an event that publishes a user's token-version bump and can happen
 * many times for the same user ({@code auth.UserRoleChanged}, {@code auth.PasswordResetCompleted}).
 *
 * <p>The outbox keeps {@code (aggregate_id, event_type)} unique so the same logical event is never stored twice.
 * Keying these events on the bare user id made every repetition look like a duplicate (#915). Every bump yields a
 * new token version, so {@code userId:tokenVersion} names exactly one occurrence: a second change gets its own
 * row, while the same bump can still never be stored twice. It fits the {@code VARCHAR(64)} column (36-character
 * UUID, a colon and at most 19 digits). Consumers read the user id from the payload, never from this key.
 */
final class TokenVersionEventAggregateId {

    private TokenVersionEventAggregateId() {
    }

    /** The aggregate id for the event publishing {@code user}'s current (already bumped) token version. */
    static String of(User user) {
        return user.getId().getValue() + ":" + user.getTokenVersion();
    }
}
