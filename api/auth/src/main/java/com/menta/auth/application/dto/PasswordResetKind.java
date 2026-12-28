package com.menta.auth.application.dto;

/** Which token an administrator's password reset issued, decided by the account status. */
public enum PasswordResetKind {

    /** A password-reset token, for an {@code ACTIVE} account. */
    PASSWORD_RESET,

    /** A fresh activation token, for a {@code PENDING_ACTIVATION} account. */
    ACTIVATION
}
