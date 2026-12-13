package com.menta.shared.auth;

/**
 * What staff see to recognise an account: how it is shown and the address it is registered with.
 *
 * @param displayName the first and last name of the profile or, for an account without one, its email
 * @param email the email the account is registered with
 */
public record UserIdentity(String displayName, String email) {
}
