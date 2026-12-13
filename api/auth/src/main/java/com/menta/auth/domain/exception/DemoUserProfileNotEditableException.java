package com.menta.auth.domain.exception;

/**
 * Thrown when an administrator asks to change the name of a demo account: its data are fixtures. It is a
 * {@link UserIsDemoException}, so it carries the same {@code USER_IS_DEMO} code as every other refusal of a demo
 * account; the type only lets the HTTP adapter word the message for this action.
 */
public class DemoUserProfileNotEditableException extends UserIsDemoException {

    public DemoUserProfileNotEditableException() {
        super("Demo accounts cannot have their name changed");
    }
}
