package com.menta.auth.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.menta.shared.domain.vo.Email;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Covers only {@link User#resetPassword(String)} — every other User behaviour
 * already has coverage elsewhere in this suite.
 */
class UserTest {

    private static final Instant NOW = Instant.parse("2030-03-15T12:00:00Z");
    private static final Instant LATER = Instant.parse("2030-03-15T13:30:00Z");

    private static User activeUser() {
        Instant now = NOW;
        return new User(
            UserId.generate(), Email.of("student@example.com"), "old-hash",
            Role.STUDENT, UserStatus.ACTIVE, now, now
        );
    }

    @Test
    void replaces_the_password_hash() {
        User user = activeUser();

        user.resetPassword("new-hash", LATER);

        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
    }

    @Test
    void bumps_token_version_in_the_same_call() {
        // The two effects are one business event (US-AUTH-006): a caller must
        // not be able to change the password without also invalidating
        // existing sessions.
        User user = activeUser();
        long before = user.getTokenVersion();

        user.resetPassword("new-hash", LATER);

        assertThat(user.getTokenVersion()).isEqualTo(before + 1);
    }

    @Test
    void rejects_a_null_hash() {
        assertThatThrownBy(() -> activeUser().resetPassword(null, LATER))
            .isInstanceOf(NullPointerException.class);
    }

    @Test
    void create_returns_an_already_active_user() {
        User user = User.create(Email.of("student@example.com"), "hash", Role.STUDENT, NOW);

        assertThat(user.isActive()).isTrue();
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getId()).isNotNull();
    }

    @Test
    void deactivate_moves_an_active_user_to_inactive() {
        User user = activeUser();

        user.deactivate(LATER);

        assertThat(user.getStatus()).isEqualTo(UserStatus.INACTIVE);
        assertThat(user.isActive()).isFalse();
    }

    @Test
    void equal_when_ids_match() {
        UserId id = UserId.generate();
        Instant now = NOW;
        User a = new User(id, Email.of("a@example.com"), "hash-a", Role.STUDENT, UserStatus.ACTIVE, now, now);
        User b = new User(id, Email.of("b@example.com"), "hash-b", Role.ADMIN, UserStatus.INACTIVE, now, now);

        assertThat(a).isEqualTo(b);
        assertThat(a).hasSameHashCodeAs(b);
    }

    @Test
    void not_equal_to_null_a_different_type_or_a_different_id() {
        User user = activeUser();

        assertThat(user).isEqualTo(user);
        assertThat(user).isNotEqualTo(null);
        assertThat(user).isNotEqualTo("not-a-user");
        assertThat(user).isNotEqualTo(activeUser());
    }

    @Test
    void to_string_reports_identity_without_the_password_hash() {
        User user = activeUser();

        assertThat(user.toString())
            .contains("id=" + user.getId())
            .contains("email=" + user.getEmail())
            .contains("role=" + user.getRole())
            .contains("status=" + user.getStatus())
            .doesNotContain("old-hash");
    }

    @Test
    void register_keeps_the_profile_and_waits_for_activation() {
        UserProfile profile = new UserProfile("Ada", "Lovelace", "+5491100000000", LocalDate.of(1990, 5, 17));

        User user = User.register(Email.of("student@example.com"), "hash", Role.STUDENT, profile, NOW);

        assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING_ACTIVATION);
        assertThat(user.getProfile()).contains(profile);
    }

    @Test
    void register_requires_a_profile() {
        Email email = Email.of("student@example.com");

        assertThatThrownBy(() -> User.register(email, "hash", Role.STUDENT, null, NOW))
            .isInstanceOf(NullPointerException.class);
    }

    @Test
    void users_created_without_a_profile_report_it_as_absent() {
        assertThat(activeUser().getProfile()).isEqualTo(Optional.empty());
        assertThat(User.create(Email.of("student@example.com"), "hash", Role.STUDENT, NOW).getProfile()).isEmpty();
    }

    @Test
    void rehydrate_with_a_profile_restores_it_and_without_one_leaves_it_absent() {
        UserProfile profile = new UserProfile("Ada", "Lovelace", "+5491100000000", null);
        Instant now = NOW;
        UserId id = UserId.generate();
        Email email = Email.of("student@example.com");

        User withProfile = User.rehydrate(id, email, "hash", Role.STUDENT, UserStatus.ACTIVE, now, now, 3L, profile);
        User withoutProfile = User.rehydrate(id, email, "hash", Role.STUDENT, UserStatus.ACTIVE, now, now, 3L);

        assertThat(withProfile.getProfile()).contains(profile);
        assertThat(withProfile.getTokenVersion()).isEqualTo(3L);
        assertThat(withoutProfile.getProfile()).isEmpty();
    }

    @Test
    void to_string_never_includes_the_profile() {
        UserProfile profile = new UserProfile("Ada", "Lovelace", "+5491100000000", null);
        User user = User.register(Email.of("student@example.com"), "hash", Role.STUDENT, profile, NOW);

        assertThat(user.toString()).doesNotContain("Ada").doesNotContain("Lovelace").doesNotContain("+5491100000000");
    }

    @Test
    void registered_and_created_users_are_never_demo() {
        UserProfile profile = new UserProfile("Ada", "Lovelace", "+5491100000000", null);

        assertThat(User.register(Email.of("student@example.com"), "hash", Role.STUDENT, profile, NOW).isDemo())
            .isFalse();
        assertThat(User.create(Email.of("student@example.com"), "hash", Role.STUDENT, NOW).isDemo()).isFalse();
        assertThat(activeUser().isDemo()).isFalse();
    }

    @Test
    void rehydrate_without_the_flag_yields_a_non_demo_user_and_with_it_restores_it() {
        Instant now = NOW;
        UserId id = UserId.generate();
        Email email = Email.of("student@example.com");

        User withoutFlag = User.rehydrate(id, email, "hash", Role.STUDENT, UserStatus.ACTIVE, now, now, 3L);
        User withProfileOnly = User.rehydrate(id, email, "hash", Role.STUDENT, UserStatus.ACTIVE, now, now, 3L, null);
        User demo = User.rehydrate(id, email, "hash", Role.STUDENT, UserStatus.ACTIVE, now, now, 3L, null, true);
        User notDemo = User.rehydrate(id, email, "hash", Role.STUDENT, UserStatus.ACTIVE, now, now, 3L, null, false);

        assertThat(withoutFlag.isDemo()).isFalse();
        assertThat(withProfileOnly.isDemo()).isFalse();
        assertThat(demo.isDemo()).isTrue();
        assertThat(notDemo.isDemo()).isFalse();
    }

    @Test
    void change_role_replaces_the_role_and_bumps_the_token_version_in_the_same_call() {
        // The role travels in the access token: changing it without bumping tokenVersion would let a
        // token carrying the old role keep authorizing until it expires.
        Instant past = NOW.minus(Duration.ofDays(1));
        User user = User.rehydrate(
            UserId.generate(), Email.of("student@example.com"), "hash", Role.STUDENT, UserStatus.ACTIVE,
            past, past, 4L
        );

        user.changeRole(Role.INSTRUCTOR, LATER);

        assertThat(user.getRole()).isEqualTo(Role.INSTRUCTOR);
        assertThat(user.getTokenVersion()).isEqualTo(5L);
        assertThat(user.getUpdatedAt()).isEqualTo(LATER);
        assertThat(user.getCreatedAt()).isEqualTo(past);
    }

    @Test
    void change_role_rejects_a_null_role() {
        assertThatThrownBy(() -> activeUser().changeRole(null, LATER)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void change_role_to_the_current_role_changes_nothing() {
        Instant past = NOW.minus(Duration.ofDays(1));
        User user = User.rehydrate(
            UserId.generate(), Email.of("student@example.com"), "hash", Role.STUDENT, UserStatus.ACTIVE,
            past, past, 4L
        );

        user.changeRole(Role.STUDENT, LATER);

        assertThat(user.getTokenVersion()).isEqualTo(4L);
        assertThat(user.getUpdatedAt()).isEqualTo(past);
    }

    private static User invitedUser() {
        return User.invite(
            Email.of("staff@example.com"), "unusable-hash", Role.RECEPTIONIST,
            new UserProfile("Ada", "Lovelace", null, null), NOW
        );
    }

    @Test
    void invite_creates_a_pending_account_that_must_choose_its_own_password() {
        User user = invitedUser();

        assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING_ACTIVATION);
        assertThat(user.isMustSetPassword()).isTrue();
        assertThat(user.isDemo()).isFalse();
        assertThat(user.getRole()).isEqualTo(Role.RECEPTIONIST);
        assertThat(user.getPasswordHash()).isEqualTo("unusable-hash");
        assertThat(user.getProfile()).contains(new UserProfile("Ada", "Lovelace", null, null));
        assertThat(user.getTokenVersion()).isEqualTo(1L);
    }

    @Test
    void invite_requires_a_profile_and_a_hash() {
        Email email = Email.of("staff@example.com");
        UserProfile profile = new UserProfile("Ada", "Lovelace", null, null);

        assertThatThrownBy(() -> User.invite(email, "hash", Role.INSTRUCTOR, null, NOW))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> User.invite(email, null, Role.INSTRUCTOR, profile, NOW))
            .isInstanceOf(NullPointerException.class);
    }

    @Test
    void other_ways_of_building_a_user_never_require_choosing_a_password() {
        Instant now = NOW;
        UserProfile profile = new UserProfile("Ada", "Lovelace", "+5491100000000", null);
        UserId id = UserId.generate();
        Email email = Email.of("student@example.com");

        assertThat(User.register(email, "hash", Role.STUDENT, profile, NOW).isMustSetPassword()).isFalse();
        assertThat(User.create(email, "hash", Role.STUDENT, NOW).isMustSetPassword()).isFalse();
        assertThat(User.rehydrate(id, email, "h", Role.STUDENT, UserStatus.ACTIVE, now, now, 1L, null, true)
            .isMustSetPassword()).isFalse();
    }

    @Test
    void rehydrate_restores_the_must_set_password_marker() {
        Instant now = NOW;
        UserId id = UserId.generate();
        Email email = Email.of("staff@example.com");

        User pending = User.rehydrate(
            id, email, "h", Role.INSTRUCTOR, UserStatus.PENDING_ACTIVATION, now, now, 1L, null, false, true
        );
        User chosen = User.rehydrate(
            id, email, "h", Role.INSTRUCTOR, UserStatus.ACTIVE, now, now, 1L, null, false, false
        );

        assertThat(pending.isMustSetPassword()).isTrue();
        assertThat(chosen.isMustSetPassword()).isFalse();
    }

    @Test
    void activate_refuses_an_account_that_must_choose_its_password() {
        User user = invitedUser();

        assertThatThrownBy(() -> user.activate(LATER)).isInstanceOf(IllegalStateException.class);

        assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING_ACTIVATION);
    }

    @Test
    void activate_with_password_stores_the_chosen_hash_clears_the_marker_and_activates() {
        User user = invitedUser();

        user.activateWithPassword("chosen-hash", LATER);

        assertThat(user.getPasswordHash()).isEqualTo("chosen-hash");
        assertThat(user.isMustSetPassword()).isFalse();
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void activate_with_password_is_only_for_pending_accounts_that_must_choose_one() {
        Instant now = NOW;
        User ordinaryPending = new User(
            UserId.generate(), Email.of("student@example.com"), "hash", Role.STUDENT,
            UserStatus.PENDING_ACTIVATION, now, now
        );
        User alreadyActive = invitedUser();
        alreadyActive.activateWithPassword("first-hash", LATER);

        assertThatThrownBy(() -> ordinaryPending.activateWithPassword("h", LATER))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> alreadyActive.activateWithPassword("second-hash", LATER))
            .isInstanceOf(IllegalStateException.class);
        assertThat(alreadyActive.getPasswordHash()).isEqualTo("first-hash");
    }

    @Test
    void activate_with_password_rejects_a_null_hash() {
        User user = invitedUser();

        assertThatThrownBy(() -> user.activateWithPassword(null, LATER)).isInstanceOf(NullPointerException.class);
        assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING_ACTIVATION);
    }

    @Test
    void the_factories_stamp_both_timestamps_with_the_instant_they_receive() {
        UserProfile profile = new UserProfile("Ada", "Lovelace", null, null);
        Email email = Email.of("student@example.com");

        for (User user : new User[] {
            User.register(email, "hash", Role.STUDENT, profile, NOW),
            User.invite(email, "hash", Role.STUDENT, profile, NOW),
            User.create(email, "hash", Role.STUDENT, NOW)
        }) {
            assertThat(user.getCreatedAt()).isEqualTo(NOW);
            assertThat(user.getUpdatedAt()).isEqualTo(NOW);
        }
    }

    @Test
    void every_mutator_stamps_updated_at_with_the_instant_it_receives_and_keeps_created_at() {
        User activated = invitedUser();
        activated.activateWithPassword("chosen-hash", LATER);
        User plainActivated = User.register(
            Email.of("student@example.com"), "hash", Role.STUDENT, new UserProfile("Ada", "Lovelace", null, null), NOW
        );
        plainActivated.activate(LATER);
        User deactivated = activeUser();
        deactivated.deactivate(LATER);
        User bumped = activeUser();
        bumped.bumpTokenVersion(LATER);
        User reset = activeUser();
        reset.resetPassword("new-hash", LATER);
        User promoted = activeUser();
        promoted.changeRole(Role.ADMIN, LATER);

        for (User user : new User[] {activated, plainActivated, deactivated, bumped, reset, promoted}) {
            assertThat(user.getUpdatedAt()).isEqualTo(LATER);
            assertThat(user.getCreatedAt()).isEqualTo(NOW);
        }
    }

    private static User userWithProfile(UserProfile profile) {
        return User.register(Email.of("student@example.com"), "hash", Role.STUDENT, profile, NOW);
    }

    @Test
    void rename_replaces_the_names_keeps_phone_and_birth_date_and_stamps_updated_at() {
        LocalDate birthDate = LocalDate.of(1990, 5, 17);
        User user = userWithProfile(new UserProfile("Ada", "Lovelace", "+5491112345678", birthDate));
        long tokenVersion = user.getTokenVersion();

        boolean changed = user.rename("  Grace ", "Hopper", LATER);

        assertThat(changed).isTrue();
        assertThat(user.getProfile()).contains(new UserProfile("Grace", "Hopper", "+5491112345678", birthDate));
        assertThat(user.getUpdatedAt()).isEqualTo(LATER);
        assertThat(user.getTokenVersion()).isEqualTo(tokenVersion);
    }

    @Test
    void rename_gives_a_nameless_account_a_profile_without_phone_nor_birth_date() {
        User user = activeUser();

        boolean changed = user.rename("Grace", "Hopper", LATER);

        assertThat(changed).isTrue();
        assertThat(user.getProfile()).contains(new UserProfile("Grace", "Hopper", null, null));
        assertThat(user.getUpdatedAt()).isEqualTo(LATER);
    }

    @Test
    void rename_to_the_same_names_changes_nothing() {
        User user = userWithProfile(new UserProfile("Ada", "Lovelace", null, null));

        boolean changed = user.rename(" Ada", "Lovelace ", LATER);

        assertThat(changed).isFalse();
        assertThat(user.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void rename_rejects_invalid_names_with_the_profile_rules_and_changes_nothing() {
        User user = userWithProfile(new UserProfile("Ada", "Lovelace", null, null));

        assertThatThrownBy(() -> user.rename("   ", "Hopper", LATER)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> user.rename("Grace", "x".repeat(UserProfile.NAME_MAX_LENGTH + 1), LATER))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(user.getProfile()).contains(new UserProfile("Ada", "Lovelace", null, null));
        assertThat(user.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void rename_requires_the_instant() {
        assertThatThrownBy(() -> activeUser().rename("Grace", "Hopper", null))
            .isInstanceOf(NullPointerException.class);
    }
}
