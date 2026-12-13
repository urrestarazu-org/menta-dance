package com.menta.auth.infrastructure.web.dto;

import com.menta.auth.application.dto.AdminPasswordResetResult;
import com.menta.auth.application.dto.PasswordResetDelivery;
import com.menta.auth.application.dto.PasswordResetKind;
import java.time.Instant;

/**
 * Response of {@code POST /api/v1/admin/users/{userId}/password-reset}.
 *
 * @param delivery how the link reaches the user
 * @param kind which token was issued
 * @param link the absolute single-use link for the {@code LINK} delivery, {@code null} for {@code EMAIL}. It is
 *     returned only here, once, and never stored; {@link #toString()} never prints it
 * @param expiresAt when the token stops working, ISO-8601 UTC
 */
public record AdminPasswordResetResponse(
    PasswordResetDelivery delivery, PasswordResetKind kind, String link, Instant expiresAt
) {

    /** Maps the use case result. */
    public static AdminPasswordResetResponse from(AdminPasswordResetResult result) {
        return new AdminPasswordResetResponse(result.delivery(), result.kind(), result.link(), result.expiresAt());
    }

    /** Deliberately omits the link: it is a credential. */
    @Override
    public String toString() {
        return "AdminPasswordResetResponse[delivery=" + delivery + ", kind=" + kind + ", expiresAt=" + expiresAt + "]";
    }
}
