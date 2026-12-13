package com.menta.auth.application.port.out;

import com.menta.auth.application.dto.UserAuditEntry;
import com.menta.auth.domain.model.UserId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Append-only audit trail of administrative changes to users.
 */
public interface UserAuditRepository {

    /** Action recorded when an administrator creates an account. */
    String USER_CREATED = "USER_CREATED";

    /** Action recorded when an administrator changes a user's role. */
    String ROLE_CHANGED = "ROLE_CHANGED";

    /**
     * Action recorded when an administrator issues a password-reset or activation token for a user (#911). The new
     * value is {@code <delivery>:<kind>}, e.g. {@code LINK:PASSWORD_RESET}; the token itself is never recorded.
     */
    String PASSWORD_RESET_ISSUED = "PASSWORD_RESET_ISSUED";

    /**
     * Action recorded when an administrator changes the first and last name of a user (#917). Previous and new
     * values are the full name, {@code <firstName> <lastName>} (up to 201 characters, within the 255 of the
     * columns); the previous value is {@code null} for an account that had no name.
     */
    String PROFILE_CHANGED = "PROFILE_CHANGED";

    /**
     * Records one audit entry. MUST participate in the caller's transaction so the entry commits with the change
     * it describes.
     *
     * @param userId the user the change applies to
     * @param actorId the administrator who made the change
     * @param action what happened, e.g. {@link #ROLE_CHANGED} or {@link #USER_CREATED}
     * @param previousValue the value before the change, or {@code null}
     * @param newValue the value after the change, or {@code null}
     * @param occurredAt when the change happened, as decided by the application
     */
    void append(
        UserId userId, UUID actorId, String action, String previousValue, String newValue, Instant occurredAt
    );

    /**
     * Reads the latest audit entries of a user, newest first (ties broken by id, so the order is stable).
     *
     * @param userId the user the entries apply to
     * @param limit the most entries to return, positive
     * @return at most {@code limit} entries; empty when the user has none
     */
    List<UserAuditEntry> findLatestByUserId(UserId userId, int limit);
}
