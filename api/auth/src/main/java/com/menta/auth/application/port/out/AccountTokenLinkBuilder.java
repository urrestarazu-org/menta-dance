package com.menta.auth.application.port.out;

/**
 * Builds the absolute links the account holder opens to use a raw token. They MUST be the same links the emails
 * carry, so a link handed over by an administrator and an emailed one lead to the same page.
 *
 * <p>The raw token is a credential: implementations never log it nor put it in an exception message.
 */
public interface AccountTokenLinkBuilder {

    /** The link to the page where the holder of an {@code ACTIVE} account chooses a new password. */
    String passwordResetLink(String rawToken);

    /** The link to the page that activates a pending account. */
    String activationLink(String rawToken);
}
