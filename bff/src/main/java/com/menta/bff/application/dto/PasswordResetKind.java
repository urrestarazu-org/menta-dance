package com.menta.bff.application.dto;

/** Which link the Auth API issued, decided by the account status. */
public enum PasswordResetKind {

    /** A password-reset link, for an active account. */
    PASSWORD_RESET,

    /** An activation link, for an account pending activation: its owner chooses the password while activating. */
    ACTIVATION
}
