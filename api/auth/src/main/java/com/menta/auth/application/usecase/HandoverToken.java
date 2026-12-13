package com.menta.auth.application.usecase;

import java.time.Instant;
import java.util.Objects;

/**
 * A freshly issued raw token that is handed to the caller instead of being emailed. Only its hash was persisted, so
 * this is the one and only copy: it must reach the person who uses it and nothing else.
 *
 * @param rawToken the raw token; {@link #toString()} never prints it
 * @param expiresAt when the token stops working
 */
public record HandoverToken(String rawToken, Instant expiresAt) {

    public HandoverToken {
        Objects.requireNonNull(rawToken, "rawToken cannot be null");
        Objects.requireNonNull(expiresAt, "expiresAt cannot be null");
    }

    /** Deliberately omits the raw token. */
    @Override
    public String toString() {
        return "HandoverToken[expiresAt=" + expiresAt + "]";
    }
}
