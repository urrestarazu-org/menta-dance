package com.menta.shared.auth;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Read contract through which Billing resolves who the buyers of the purchases it shows to an administrator are
 * (#924): a name and an email per user id, in one batch.
 *
 * <p>Deliberately the smallest contract that answers the question. It never returns a {@code User}, a role, a
 * status or a credential, and it is meant for staff-facing views only.</p>
 */
public interface UserIdentityPort {

    /**
     * Resolves the identity of the given users in a single batch, however many ids are asked.
     *
     * <p>The result is immutable and holds only the users that exist, keyed by their id; an unknown id is simply
     * absent, never an error. Duplicate and {@code null} ids are ignored, and an empty input returns an empty map
     * without any lookup. The method throws only for an infrastructure failure.</p>
     *
     * @param userIds the users to resolve; must not be {@code null}
     * @return the identity of each existing user, never {@code null}
     * @throws NullPointerException if {@code userIds} is {@code null}
     */
    Map<UUID, UserIdentity> identitiesOf(Collection<UUID> userIds);
}
