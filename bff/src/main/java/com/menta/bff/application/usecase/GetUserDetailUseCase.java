package com.menta.bff.application.usecase;

/**
 * Use case that reads one account and its latest changes for the administrator's detail page (#911).
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface GetUserDetailUseCase {

    /**
     * Reads the account. An id that is not a UUID reads as not found without calling the API; a missing access token
     * reads as unavailable. A failure never throws: it reads as the outcome that names it.
     *
     * @param accessToken caller's access token
     * @param userId      identifier of the account, as it came in the path
     * @return the account worded for the page, or the outcome that explains why there is none
     */
    UserDetailView execute(String accessToken, String userId);
}
