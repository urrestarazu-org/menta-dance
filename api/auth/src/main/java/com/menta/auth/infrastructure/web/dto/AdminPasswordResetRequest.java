package com.menta.auth.infrastructure.web.dto;

import com.menta.auth.application.dto.PasswordResetDelivery;
import jakarta.validation.constraints.NotNull;

/** Body of {@code POST /api/v1/admin/users/{userId}/password-reset}. */
public record AdminPasswordResetRequest(@NotNull PasswordResetDelivery delivery) {
}
