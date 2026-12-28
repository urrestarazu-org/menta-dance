package com.menta.bff.application.dto;

import java.time.Instant;

/**
 * What the Auth API issued for an administrator's password reset.
 *
 * @param delivery  how the link reaches the account owner
 * @param kind      which link was issued
 * @param link      the absolute single-use link for {@link PasswordResetDelivery#LINK}, {@code null} for
 *                  {@code EMAIL}. It is a credential: {@link #toString()} never prints it
 * @param expiresAt when the link stops working
 */
public record IssuedPasswordReset(
        PasswordResetDelivery delivery, PasswordResetKind kind, String link, Instant expiresAt) {

    /** Deliberately omits the link. */
    @Override
    public String toString() {
        return "IssuedPasswordReset[delivery=" + delivery + ", kind=" + kind + ", expiresAt=" + expiresAt + "]";
    }
}
