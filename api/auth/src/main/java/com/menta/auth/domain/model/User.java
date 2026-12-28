package com.menta.auth.domain.model;

import com.menta.shared.domain.vo.Email;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * User domain entity.
 * Pure POJO without framework annotations (no JPA, no Spring).
 */
public class User {

    private UserId id;
    private Email email;
    private String passwordHash;
    private Role role;
    private UserStatus status;
    private Instant createdAt;
    private Instant updatedAt;
    private long tokenVersion;
    /** Personal data; absent for accounts that predate the profile (demo, admin, E2E and legacy rows). */
    private UserProfile profile;
    /** Marks demo/test accounts so no outgoing email is addressed to them. Never set by registration. */
    private boolean demo;
    /**
     * True while an account created by an administrator has not yet had its holder choose a password: its stored
     * hash is a random, unusable placeholder and activation must collect the real one.
     */
    private boolean mustSetPassword;

    public User(
        UserId id,
        Email email,
        String passwordHash,
        Role role,
        UserStatus status,
        Instant createdAt,
        Instant updatedAt
    ) {
        this(id, email, passwordHash, role, status, createdAt, updatedAt, DEFAULT_TOKEN_VERSION, null, false, false);
    }

    private User(
        UserId id,
        Email email,
        String passwordHash,
        Role role,
        UserStatus status,
        Instant createdAt,
        Instant updatedAt,
        long tokenVersion,
        UserProfile profile,
        boolean demo,
        boolean mustSetPassword
    ) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.tokenVersion = tokenVersion;
        this.profile = profile;
        this.demo = demo;
        this.mustSetPassword = mustSetPassword;
    }

    /** Default token_version for newly-minted auth_users rows (ADR-0025 V2 DDL). */
    private static final long DEFAULT_TOKEN_VERSION = 1L;

    /**
     * Registers a public user that must prove email ownership before login.
     *
     * @param profile the personal data given at registration, never null
     * @param now the creation instant, taken from the application clock (the domain has no clock of its own)
     */
    public static User register(Email email, String passwordHash, Role role, UserProfile profile, Instant now) {
        Objects.requireNonNull(profile, "profile cannot be null");
        return new User(
            UserId.generate(),
            email,
            passwordHash,
            role,
            UserStatus.PENDING_ACTIVATION,
            now,
            now,
            DEFAULT_TOKEN_VERSION,
            profile,
            false,
            false
        );
    }

    /**
     * Creates a pending account on behalf of an administrator. The holder has not chosen a password yet: the
     * given hash is an unusable placeholder that nobody can authenticate with, and activation must replace it.
     *
     * @param unusablePasswordHash a hash of a random secret that is never disclosed, never null
     * @param profile the personal data the administrator entered, never null
     * @param now the creation instant, taken from the application clock
     */
    public static User invite(
        Email email, String unusablePasswordHash, Role role, UserProfile profile, Instant now
    ) {
        Objects.requireNonNull(unusablePasswordHash, "unusablePasswordHash cannot be null");
        Objects.requireNonNull(profile, "profile cannot be null");
        return new User(
            UserId.generate(),
            email,
            unusablePasswordHash,
            role,
            UserStatus.PENDING_ACTIVATION,
            now,
            now,
            DEFAULT_TOKEN_VERSION,
            profile,
            false,
            true
        );
    }

    /**
     * Creates an already-active user for trusted provisioning flows.
     *
     * @param now the creation instant, taken from the application clock
     */
    public static User create(Email email, String passwordHash, Role role, Instant now) {
        return new User(
            UserId.generate(),
            email,
            passwordHash,
            role,
            UserStatus.ACTIVE,
            now,
            now,
            DEFAULT_TOKEN_VERSION,
            null,
            false,
            false
        );
    }

    /**
     * Rebuilds a user from persisted state, trusting the stored status and timestamps.
     *
     * <p>Unlike {@link #register} and {@link #create}, nothing is generated here: the id, the status, the
     * timestamps and the token version come from storage as they are.
     *
     * @return the user as it was persisted
     */
    public static User rehydrate(
        UserId id,
        Email email,
        String passwordHash,
        Role role,
        UserStatus status,
        Instant createdAt,
        Instant updatedAt,
        long tokenVersion
    ) {
        return new User(id, email, passwordHash, role, status, createdAt, updatedAt, tokenVersion, null, false, false);
    }

    /**
     * Rebuilds a user from persisted state, including the personal data given at registration.
     *
     * @param profile the stored profile, or {@code null} for accounts that never had one
     * @return the user as it was persisted
     */
    public static User rehydrate(
        UserId id,
        Email email,
        String passwordHash,
        Role role,
        UserStatus status,
        Instant createdAt,
        Instant updatedAt,
        long tokenVersion,
        UserProfile profile
    ) {
        return new User(
            id, email, passwordHash, role, status, createdAt, updatedAt, tokenVersion, profile, false, false
        );
    }

    /**
     * Rebuilds a user from persisted state, including the demo/test marker.
     *
     * @param profile the stored profile, or {@code null} for accounts that never had one
     * @param demo whether the account is a demo/test account that must receive no outgoing email
     * @return the user as it was persisted
     */
    public static User rehydrate(
        UserId id,
        Email email,
        String passwordHash,
        Role role,
        UserStatus status,
        Instant createdAt,
        Instant updatedAt,
        long tokenVersion,
        UserProfile profile,
        boolean demo
    ) {
        return new User(
            id, email, passwordHash, role, status, createdAt, updatedAt, tokenVersion, profile, demo, false
        );
    }

    /**
     * Rebuilds a user from persisted state, including whether its holder still has to choose a password.
     *
     * @param profile the stored profile, or {@code null} for accounts that never had one
     * @param demo whether the account is a demo/test account that must receive no outgoing email
     * @param mustSetPassword whether the stored hash is an unusable placeholder awaiting the holder's choice
     * @return the user as it was persisted
     */
    public static User rehydrate(
        UserId id,
        Email email,
        String passwordHash,
        Role role,
        UserStatus status,
        Instant createdAt,
        Instant updatedAt,
        long tokenVersion,
        UserProfile profile,
        boolean demo,
        boolean mustSetPassword
    ) {
        return new User(
            id, email, passwordHash, role, status, createdAt, updatedAt, tokenVersion, profile, demo,
            mustSetPassword
        );
    }

    /**
     * Moves a pending account to {@code ACTIVE}.
     *
     * @param now the instant of the change, taken from the application clock
     * @throws IllegalStateException when the account is not pending activation, or when its holder still has to
     *     choose a password (use {@link #activateWithPassword})
     */
    public void activate(Instant now) {
        if (this.status != UserStatus.PENDING_ACTIVATION) {
            throw new IllegalStateException("Only a user pending activation can be activated");
        }
        if (this.mustSetPassword) {
            throw new IllegalStateException("A user that must choose a password cannot be activated without one");
        }
        this.status = UserStatus.ACTIVE;
        this.updatedAt = now;
    }

    /**
     * Activates an account created by an administrator, replacing the unusable placeholder with the password its
     * holder chose. Storing the password, clearing the marker and activating are one business event.
     *
     * @param chosenPasswordHash the hash of the password the holder chose, never null
     * @param now the instant of the change, taken from the application clock
     * @throws IllegalStateException when the account is not pending activation or did not need a password
     */
    public void activateWithPassword(String chosenPasswordHash, Instant now) {
        Objects.requireNonNull(chosenPasswordHash, "chosenPasswordHash cannot be null");
        if (this.status != UserStatus.PENDING_ACTIVATION || !this.mustSetPassword) {
            throw new IllegalStateException("Only a pending user that must choose a password takes one on activation");
        }
        this.passwordHash = chosenPasswordHash;
        this.mustSetPassword = false;
        this.status = UserStatus.ACTIVE;
        this.updatedAt = now;
    }

    /**
     * Marks the account as {@code INACTIVE}.
     *
     * <p>Unlike {@link #activate(Instant)}, this transition has no precondition on the current status. The change is
     * persisted by the caller through the repository.
     *
     * @param now the instant of the change, taken from the application clock
     */
    public void deactivate(Instant now) {
        this.status = UserStatus.INACTIVE;
        this.updatedAt = now;
    }

    /**
     * Compromise path: increment tokenVersion by 1. All previously-issued
     * refresh tokens carrying the OLD token_version will fail their family
     * check on next presentation (auth-refresh spec: tokenVersion viejo).
     * Persisted by the caller via UserRepository#save.
     *
     * @param now the instant of the change, taken from the application clock
     */
    public void bumpTokenVersion(Instant now) {
        this.tokenVersion += 1;
        this.updatedAt = now;
    }

    /**
     * Replaces the password hash after a successful reset (US-AUTH-006) and
     * bumps tokenVersion in the same call, so a caller cannot persist a
     * changed password without also invalidating existing refresh tokens —
     * changing the credential and closing prior sessions are one business
     * event, not two independent calls a caller might forget to pair.
     *
     * @param now the instant of the change, taken from the application clock
     */
    public void resetPassword(String newPasswordHash, Instant now) {
        this.passwordHash = Objects.requireNonNull(newPasswordHash, "newPasswordHash cannot be null");
        this.tokenVersion += 1;
        this.updatedAt = now;
    }

    /**
     * Replaces the role and bumps tokenVersion in the same call: the role travels in the access token, so a
     * caller cannot persist a role change without also invalidating the tokens that carry the old one.
     *
     * <p>Assigning the role the user already has changes nothing (no bump, no timestamp update).
     * Persisted by the caller via UserRepository#save.
     *
     * @param newRole the role to assign, never null
     * @param now the instant of the change, taken from the application clock
     */
    public void changeRole(Role newRole, Instant now) {
        Objects.requireNonNull(newRole, "newRole cannot be null");
        if (this.role == newRole) {
            return;
        }
        this.role = newRole;
        this.tokenVersion += 1;
        this.updatedAt = now;
    }

    /**
     * Gives the holder a new first and last name, keeping the phone and the birth date (an account without profile
     * gets one without them). The names follow the {@link UserProfile} rules, the same as at registration and at
     * account creation. The name is not part of the access token, so this neither bumps the token version nor
     * closes any session.
     *
     * @param now the instant of the change, taken from the application clock
     * @return {@code true} when the stored names changed; {@code false} when they already were these (after
     *     trimming) and nothing was touched
     * @throws IllegalArgumentException when a name is blank or longer than {@value UserProfile#NAME_MAX_LENGTH}
     */
    public boolean rename(String firstName, String lastName, Instant now) {
        Objects.requireNonNull(now, "now cannot be null");
        String phone = profile == null ? null : profile.phone();
        LocalDate birthDate = profile == null ? null : profile.birthDate();
        UserProfile renamed = new UserProfile(firstName, lastName, phone, birthDate);
        if (renamed.equals(profile)) {
            return false;
        }
        this.profile = renamed;
        this.updatedAt = now;
        return true;
    }

    /**
     * Whether the holder still has to choose a password, because an administrator created the account and its
     * stored hash is an unusable placeholder.
     */
    public boolean isMustSetPassword() {
        return mustSetPassword;
    }

    public boolean isActive() {
        return this.status == UserStatus.ACTIVE;
    }

    // Getters
    public UserId getId() {
        return id;
    }

    public Email getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Role getRole() {
        return role;
    }

    public UserStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getTokenVersion() {
        return tokenVersion;
    }

    /**
     * Whether this is a demo/test account. Demo accounts are never addressed by outgoing emails.
     */
    public boolean isDemo() {
        return demo;
    }

    /**
     * Personal data given at registration.
     *
     * @return the profile, or empty for accounts that never had one
     */
    public Optional<UserProfile> getProfile() {
        return Optional.ofNullable(profile);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        User user = (User) o;
        return Objects.equals(id, user.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "User{id=" + id + ", email=" + email + ", role=" + role
            + ", status=" + status + ", tokenVersion=" + tokenVersion + "}";
    }
}
