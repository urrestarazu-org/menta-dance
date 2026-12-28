package com.menta.auth.application.dto;

import java.time.Instant;
import java.util.Objects;

/**
 * What an administrator's password reset issued.
 *
 * @param delivery how the link reaches the user
 * @param kind which token was issued
 * @param expiresAt when the token stops working
 * @param link the absolute single-use link, only for {@link PasswordResetDelivery#LINK}; {@code null} otherwise.
 *     It grants a password change, so {@link #toString()} never prints it
 */
public record AdminPasswordResetResult(
    PasswordResetDelivery delivery, PasswordResetKind kind, Instant expiresAt, String link
) {

    /**
     * Validates the components and that a link is present exactly when the delivery is {@code LINK}.
     *
     * @throws NullPointerException when delivery, kind or expiresAt is null
     * @throws IllegalArgumentException when the link does not match the delivery
     */
    public AdminPasswordResetResult {
        Objects.requireNonNull(delivery, "delivery cannot be null");
        Objects.requireNonNull(kind, "kind cannot be null");
        Objects.requireNonNull(expiresAt, "expiresAt cannot be null");
        if ((delivery == PasswordResetDelivery.LINK) == (link == null || link.isBlank())) {
            throw new IllegalArgumentException("a link is returned only, and always, for the LINK delivery");
        }
    }

    /** The token was emailed to the account's own address. */
    public static AdminPasswordResetResult emailed(PasswordResetKind kind, Instant expiresAt) {
        return new AdminPasswordResetResult(PasswordResetDelivery.EMAIL, kind, expiresAt, null);
    }

    /** The token is handed to the administrator once, inside the link. */
    public static AdminPasswordResetResult linked(PasswordResetKind kind, Instant expiresAt, String link) {
        return new AdminPasswordResetResult(PasswordResetDelivery.LINK, kind, expiresAt, link);
    }

    /** Deliberately omits the link: it is a credential. */
    @Override
    public String toString() {
        return "AdminPasswordResetResult[delivery=" + delivery + ", kind=" + kind + ", expiresAt=" + expiresAt + "]";
    }
}
