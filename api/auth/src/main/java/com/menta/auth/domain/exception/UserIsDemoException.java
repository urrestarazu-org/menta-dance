package com.menta.auth.domain.exception;

import com.menta.shared.domain.exceptions.BusinessException;

/**
 * Thrown when an administrator asks for a password reset or an activation link for a demo account (see also
 * {@link DemoUserProfileNotEditableException}). Demo accounts
 * never receive email and their credentials are fixtures, so no token is ever issued for them.
 */
public class UserIsDemoException extends BusinessException {

    private static final String ERROR_CODE = "USER_IS_DEMO";

    public UserIsDemoException() {
        this("Demo accounts cannot get a password reset");
    }

    /** For the refusals of other actions on a demo account, which keep the same code. */
    protected UserIsDemoException(String message) {
        super(ERROR_CODE, message);
    }
}
