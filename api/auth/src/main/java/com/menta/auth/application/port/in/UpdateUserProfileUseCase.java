package com.menta.auth.application.port.in;

import com.menta.auth.application.dto.UpdateUserProfileCommand;
import com.menta.auth.application.dto.UserSummary;

/** Application-layer entry point for an administrator changing the first and last name of a user (#917). */
public interface UpdateUserProfileUseCase {

    /**
     * Gives the user a new first and last name and audits the change. The name is not part of the access token,
     * so no session is closed and the token version is not bumped.
     *
     * <p>Sending the names the user already has (after trimming) is an idempotent success: nothing is written and
     * nothing is audited.
     *
     * @return the user after the change
     * @throws com.menta.auth.domain.exception.UserNotFoundException when the user does not exist
     * @throws com.menta.auth.domain.exception.DemoUserProfileNotEditableException when it is a demo account
     * @throws IllegalArgumentException when a name is blank or longer than the profile allows
     */
    UserSummary updateProfile(UpdateUserProfileCommand command);
}
