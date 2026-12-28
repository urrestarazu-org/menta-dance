package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.IssuedPasswordReset;
import com.menta.bff.application.dto.PasswordResetDelivery;
import com.menta.bff.application.port.out.AdminUsersApiClient;
import com.menta.bff.application.usecase.IssuePasswordResetResult.Outcome;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of {@link IssuePasswordResetUseCase} (#911). Which link the account gets, and whether it may get
 * one at all, is decided by the Auth API; this class only refuses what can never be sent, words the expiry in the
 * academy's zone and translates the port's failures into results. A failure is logged by its class only: neither
 * the token, the link nor the account (id, email) may reach a log.
 *
 * <p>The email only words the answer ("we sent it to ..."): it comes from the list the administrator was looking at
 * and is never sent to the API, which mails the address it has on record. One that does not look like an email is
 * dropped and the answer is worded without it.
 * </p>
 */
@Slf4j
@RequiredArgsConstructor
public class IssuePasswordResetUseCaseImpl implements IssuePasswordResetUseCase {

    /** An email is at most 254 characters long; a longer value did not come from the list. */
    private static final int MAX_EMAIL_LENGTH = 254;

    private final AdminUsersApiClient adminUsersApiClient;
    private final ZoneId displayZone;

    @Override
    public IssuePasswordResetResult execute(String accessToken, String userId, String delivery, String email) {
        if (accessToken == null || accessToken.isBlank()) {
            return IssuePasswordResetResult.of(Outcome.UNAVAILABLE);
        }
        String id = UuidFormat.normalize(userId);
        PasswordResetDelivery mode = parseDelivery(delivery);
        if (id == null || mode == null) {
            return IssuePasswordResetResult.of(Outcome.INVALID);
        }
        try {
            IssuedPasswordReset issued = adminUsersApiClient.issuePasswordReset(accessToken, id, mode);
            Outcome outcome = issued.delivery() == PasswordResetDelivery.LINK
                    ? Outcome.LINK_ISSUED : Outcome.EMAIL_SENT;
            return new IssuePasswordResetResult(outcome, issued.kind(), issued.link(),
                    ClassLabels.moment(issued.expiresAt(), displayZone), displayEmail(email));
        } catch (AdminUsersApiClient.UserNotFoundException e) {
            return IssuePasswordResetResult.of(Outcome.USER_NOT_FOUND);
        } catch (AdminUsersApiClient.UserIsDemoException e) {
            return IssuePasswordResetResult.of(Outcome.DEMO);
        } catch (AdminUsersApiClient.UserNotEligibleForPasswordResetException e) {
            return IssuePasswordResetResult.of(Outcome.NOT_ELIGIBLE);
        } catch (AdminUsersApiClient.InvalidRequestException e) {
            log.warn("Password reset refused by the Auth API: {}", e.getClass().getSimpleName());
            return IssuePasswordResetResult.of(Outcome.INVALID);
        } catch (AdminUsersApiClient.ServiceUnavailableException e) {
            log.warn("Password reset unavailable: {}", e.getClass().getSimpleName());
            return IssuePasswordResetResult.of(Outcome.UNAVAILABLE);
        }
    }

    private static PasswordResetDelivery parseDelivery(String delivery) {
        if (delivery == null) {
            return null;
        }
        try {
            return PasswordResetDelivery.valueOf(delivery.strip());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String displayEmail(String email) {
        if (email == null) {
            return null;
        }
        String value = email.strip();
        return value.length() <= MAX_EMAIL_LENGTH && value.indexOf('@') > 0 ? value : null;
    }
}
