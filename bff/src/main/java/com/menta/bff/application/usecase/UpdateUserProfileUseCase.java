package com.menta.bff.application.usecase;

/**
 * Use case that changes the first and last name of an account, for the administrator's edit screen (#917).
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface UpdateUserProfileUseCase {

    /**
     * Changes the name of an account. Anything that can never be sent is refused without calling the API: a
     * missing access token, an id that is not a UUID (it becomes a path segment) and names that are blank or over
     * 100 characters once trimmed. A failure never throws: it reads as the result that names it.
     *
     * @param accessToken caller's access token
     * @param userId      identifier of the account, as submitted
     * @param firstName   new given name, as submitted
     * @param lastName    new family name, as submitted
     * @return how the attempt ended
     */
    UpdateUserProfileResult execute(String accessToken, String userId, String firstName, String lastName);
}
