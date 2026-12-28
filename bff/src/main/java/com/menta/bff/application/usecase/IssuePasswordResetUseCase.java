package com.menta.bff.application.usecase;

/**
 * Use case that lets the owner of an account choose a new password, for the administrator's users screen (#911).
 * The administrator never learns nor sets the password: the Auth API emails the usual link, or returns a single-use
 * link once for the administrator to hand over.
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface IssuePasswordResetUseCase {

    /**
     * Asks the Auth API for the link. Anything that can never be sent is refused without calling the API: a
     * missing access token, an id that is not a UUID (it becomes a path segment) and a delivery that is not
     * {@code EMAIL} or {@code LINK}. A failure never throws: it reads as the result that names it.
     *
     * @param accessToken caller's access token
     * @param userId      identifier of the account, as submitted
     * @param delivery    {@code EMAIL} or {@code LINK}, as submitted
     * @param email       email of the account as the list showed it, only to word the answer; it is never sent
     * @return how the attempt ended
     */
    IssuePasswordResetResult execute(String accessToken, String userId, String delivery, String email);
}
