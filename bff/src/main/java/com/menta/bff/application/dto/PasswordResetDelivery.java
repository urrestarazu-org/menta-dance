package com.menta.bff.application.dto;

/** How the link to choose a new password reaches the account owner. */
public enum PasswordResetDelivery {

    /** The Auth API emails it to the account's own address. */
    EMAIL,

    /** The Auth API returns it once, for the administrator to hand over by another channel. */
    LINK
}
