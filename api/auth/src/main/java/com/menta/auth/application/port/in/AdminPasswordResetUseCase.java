package com.menta.auth.application.port.in;

import com.menta.auth.application.dto.AdminPasswordResetCommand;
import com.menta.auth.application.dto.AdminPasswordResetResult;

/** Application-layer entry point for an administrator letting a user choose a new password. */
public interface AdminPasswordResetUseCase {

    /**
     * Issues the token that lets the user choose their own password and delivers it as asked. The administrator
     * never learns nor sets the password.
     *
     * <p>An {@code ACTIVE} account gets a password-reset token and a {@code PENDING_ACTIVATION} one a fresh
     * activation token; either way the user's previous active tokens of that kind stop working.
     *
     * @return what was issued; it carries the link only for the {@code LINK} delivery
     * @throws com.menta.auth.domain.exception.UserNotFoundException when the user does not exist
     * @throws com.menta.auth.domain.exception.UserIsDemoException when the user is a demo account
     * @throws com.menta.auth.domain.exception.UserNotEligibleForPasswordResetException when the account is
     *     {@code INACTIVE}, {@code SUSPENDED} or {@code LOCKED}
     */
    AdminPasswordResetResult issue(AdminPasswordResetCommand command);
}
