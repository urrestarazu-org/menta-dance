package com.menta.auth.domain.exception;

import com.menta.auth.domain.model.UserStatus;
import com.menta.shared.domain.exceptions.BusinessException;

/**
 * Thrown when an administrator asks for a password reset for an account whose status does not allow one:
 * {@code INACTIVE}, {@code SUSPENDED} or {@code LOCKED}. Only an {@code ACTIVE} account gets a reset token and only
 * a {@code PENDING_ACTIVATION} one gets a fresh activation token; resetting the password of a frozen account would
 * not let its holder in anyway, and must never be a way around the freeze.
 */
public class UserNotEligibleForPasswordResetException extends BusinessException {

    private static final String ERROR_CODE = "USER_NOT_ELIGIBLE_FOR_PASSWORD_RESET";

    public UserNotEligibleForPasswordResetException(UserStatus status) {
        super(ERROR_CODE, "Account status does not allow a password reset: " + status);
    }
}
