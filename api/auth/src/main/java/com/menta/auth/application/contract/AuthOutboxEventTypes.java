package com.menta.auth.application.contract;

/**
 * Canonical event type constants for the auth module's outbox events (ADR-0030).
 *
 * <h2>Why constants instead of an enum?</h2>
 *
 * <p>Event types are stored as strings in the database ({@code event_type} column)
 * and matched by consumers. Using {@code String} constants allows:
 * </p>
 * <ul>
 *   <li>Direct use in annotations (e.g., {@code @ConditionalOnProperty})</li>
 *   <li>Easy serialization without enum ordinal issues</li>
 *   <li>Pattern matching in SQL queries ({@code WHERE event_type LIKE 'auth.%'})</li>
 * </ul>
 *
 * <h2>Naming convention</h2>
 *
 * <p>Event types follow the pattern {@code <module>.<EventName>}:
 * </p>
 * <ul>
 *   <li>{@code auth.RefreshRevoked} — refresh token was explicitly revoked</li>
 *   <li>{@code auth.UserLoggedOut} — user logged out (all tokens invalidated)</li>
 *   <li>{@code auth.UserRoleChanged} — an administrator changed a user's role (access tokens with the old
 *       role are invalidated)</li>
 * </ul>
 *
 * <h2>Token-version payload contract (#918)</h2>
 *
 * <p>Four events publish a user's token version so {@code TokenVersionOutboxEventHandler} can project it to Redis
 * and revoke access tokens issued under an older version: {@link #REFRESH_REVOKED}, {@link #USER_LOGGED_OUT},
 * {@link #PASSWORD_RESET_COMPLETED} and {@link #USER_ROLE_CHANGED}. The handler rejects a row without them, the
 * row ends {@code DEAD}, and the revocation never reaches Redis, so every producer MUST write:
 * </p>
 * <ul>
 *   <li>{@code userId} (string, required): the user whose version is projected. The outbox
 *       {@code aggregate_id} is never a substitute: it is a family, refresh or occurrence key.</li>
 *   <li>{@code newTokenVersion} (number, required; {@link #USER_LOGGED_OUT} names it {@code tokenVersion}): the
 *       user's version as stored in the database when the event was written. It is the version to project, never
 *       a stale or derived value.</li>
 *   <li>{@code reason} (string, optional, {@link #REFRESH_REVOKED} only): {@code compromised},
 *       {@code compromised_at_logout} (the version was bumped) or {@code stale_token_version} (nothing was
 *       bumped; the payload carries the user's current, already higher version).</li>
 * </ul>
 *
 * <p>The projection is monotonic, so replays and out-of-order delivery never lower a version. Because the
 * {@code (aggregate_id, event_type)} pair is unique, an event that can repeat for one user needs an
 * {@code aggregate_id} per occurrence (see {@code TokenVersionEventAggregateId}); {@link #REFRESH_REVOKED} is
 * keyed by the token family, which is revoked, and so closed to a second event, by the event itself.
 * </p>
 *
 * <h2>Retired event types (#672)</h2>
 *
 * <p>{@code auth.AuthUserLoggedIn} and {@code auth.RefreshRotated} are no longer produced and
 * their constants were removed: no handler ever consumed them after #88, so every login and
 * refresh persisted a row that failed forever. Rows of those types may still exist in databases
 * created by older builds; the reconciler's attempt cap parks them as {@code DEAD} on their first
 * retry. Do not reintroduce a constant without a handler that claims it.
 *
 * <h2>Stability contract</h2>
 *
 * <p>These values are <b>part of the public API</b>. Consumers (including future
 * cross-module listeners) match on these exact strings. Changing them requires
 * a migration strategy: either dual-write during transition or a database
 * migration to update existing rows.
 * </p>
 *
 * @see com.menta.auth.application.port.out.OutboxAppender
 */
public final class AuthOutboxEventTypes {

    public static final String REFRESH_REVOKED = "auth.RefreshRevoked";
    public static final String USER_LOGGED_OUT = "auth.UserLoggedOut";

    /**
     * Durable delivery request for a pending account's activation email
     * (auth-account-activation spec: "Dispatch seguro del outbox"). The
     * outbox row carries only {@code activationTokenId} — never the raw
     * token — per design.md "Dispatch del outbox".
     */
    public static final String ACCOUNT_ACTIVATION_REQUESTED = "auth.AccountActivationRequested";

    /**
     * Durable delivery request for a password-reset email (US-AUTH-005). Same
     * shape and rationale as {@link #ACCOUNT_ACTIVATION_REQUESTED}: the row
     * carries only {@code passwordResetTokenId} — never the raw token.
     */
    public static final String PASSWORD_RESET_REQUESTED = "auth.PasswordResetRequested";

    /**
     * A password reset actually completed (US-AUTH-006 / #88 follow-up). The
     * domain method that changes the password also bumps the user's
     * tokenVersion in the same call, but that in-memory bump is invisible to
     * Redis until something publishes it through the outbox — this event is
     * that publication, carrying {@code userId} and {@code newTokenVersion}
     * so {@code TokenVersionOutboxEventHandler} can project it.
     */
    public static final String PASSWORD_RESET_COMPLETED = "auth.PasswordResetCompleted";

    /**
     * An administrator changed a user's role (#378). The domain method that changes the role also bumps the
     * user's tokenVersion, and this event publishes it, carrying {@code userId} and {@code newTokenVersion}, so
     * {@code TokenVersionOutboxEventHandler} can project it and access tokens issued with the old role stop
     * authorizing.
     */
    public static final String USER_ROLE_CHANGED = "auth.UserRoleChanged";

    private AuthOutboxEventTypes() {
        // Constant holder.
    }
}
