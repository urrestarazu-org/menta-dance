package com.menta.auth.application.dto;

/** How the password-reset (or activation) link issued by an administrator reaches the account holder. */
public enum PasswordResetDelivery {

    /** The usual email, sent to the account's own address through the outbox. */
    EMAIL,

    /**
     * The link is returned once to the administrator, who hands it over through another channel. Nothing is
     * emailed and no copy of the raw token is kept.
     */
    LINK
}
