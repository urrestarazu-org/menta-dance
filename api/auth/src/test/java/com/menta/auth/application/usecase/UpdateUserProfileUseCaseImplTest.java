package com.menta.auth.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.auth.application.dto.UpdateUserProfileCommand;
import com.menta.auth.application.dto.UserSummary;
import com.menta.auth.application.port.out.Clock;
import com.menta.auth.application.port.out.UserAdminRepository;
import com.menta.auth.application.port.out.UserAuditRepository;
import com.menta.auth.domain.exception.DemoUserProfileNotEditableException;
import com.menta.auth.domain.exception.UserNotFoundException;
import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.User;
import com.menta.auth.domain.model.UserId;
import com.menta.auth.domain.model.UserProfile;
import com.menta.auth.domain.model.UserStatus;
import com.menta.auth.domain.repository.UserRepository;
import com.menta.shared.domain.vo.Email;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UpdateUserProfileUseCaseImplTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-13T12:00:00Z");
    private static final UUID ACTOR_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");

    @Mock private UserAdminRepository userAdminRepository;
    @Mock private UserRepository userRepository;
    @Mock private UserAuditRepository userAuditRepository;
    @Mock private Clock clock;

    private UpdateUserProfileUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new UpdateUserProfileUseCaseImpl(userAdminRepository, userRepository, userAuditRepository, clock);
    }

    private static User userNamed(String first, String last) {
        Instant created = Instant.parse("2026-01-01T00:00:00Z");
        return User.register(
            Email.of(UUID.randomUUID() + "@example.com"), "hash", Role.STUDENT,
            new UserProfile(first, last, "+5491112345678", null), created
        );
    }

    private static User nameless() {
        Instant created = Instant.parse("2026-01-01T00:00:00Z");
        return User.rehydrate(
            UserId.generate(), Email.of(UUID.randomUUID() + "@example.com"), "hash", Role.STUDENT,
            UserStatus.ACTIVE, created, created, 3L
        );
    }

    private void found(User user) {
        when(userAdminRepository.findByIdForUpdate(user.getId())).thenReturn(Optional.of(user));
    }

    private static UpdateUserProfileCommand command(User target, String first, String last) {
        return new UpdateUserProfileCommand(ACTOR_ID, target.getId().getValue(), first, last);
    }

    @Test
    void renames_saves_and_audits_the_previous_and_new_name_in_that_order() {
        User target = userNamed("Ada", "Lovelace");
        found(target);
        when(clock.now()).thenReturn(FIXED_NOW);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary result = useCase.updateProfile(command(target, " Grace ", "Hopper"));

        assertThat(result.firstName()).isEqualTo("Grace");
        assertThat(result.lastName()).isEqualTo("Hopper");
        assertThat(result.id()).isEqualTo(target.getId().getValue().toString());
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        InOrder order = inOrder(userRepository, userAuditRepository);
        order.verify(userRepository).save(saved.capture());
        order.verify(userAuditRepository).append(
            target.getId(), ACTOR_ID, UserAuditRepository.PROFILE_CHANGED, "Ada Lovelace", "Grace Hopper", FIXED_NOW
        );
        assertThat(saved.getValue().getUpdatedAt()).isEqualTo(FIXED_NOW);
        assertThat(saved.getValue().getTokenVersion()).isEqualTo(target.getTokenVersion());
    }

    @Test
    void audits_a_null_previous_value_for_an_account_without_name() {
        User target = nameless();
        found(target);
        when(clock.now()).thenReturn(FIXED_NOW);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        useCase.updateProfile(command(target, "Grace", "Hopper"));

        verify(userAuditRepository).append(
            target.getId(), ACTOR_ID, UserAuditRepository.PROFILE_CHANGED, null, "Grace Hopper", FIXED_NOW
        );
    }

    @Test
    void the_same_name_is_an_idempotent_success_without_save_nor_audit() {
        User target = userNamed("Ada", "Lovelace");
        found(target);
        when(clock.now()).thenReturn(FIXED_NOW);

        UserSummary result = useCase.updateProfile(command(target, "Ada ", " Lovelace"));

        assertThat(result.firstName()).isEqualTo("Ada");
        verifyNoInteractions(userRepository, userAuditRepository);
    }

    @Test
    void an_unknown_user_is_not_found() {
        UserId id = UserId.generate();
        when(userAdminRepository.findByIdForUpdate(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.updateProfile(
            new UpdateUserProfileCommand(ACTOR_ID, id.getValue(), "Grace", "Hopper")
        )).isInstanceOf(UserNotFoundException.class);
        verifyNoInteractions(userRepository, userAuditRepository);
    }

    @Test
    void a_demo_account_is_refused_untouched() {
        Instant created = Instant.parse("2026-01-01T00:00:00Z");
        User demo = User.rehydrate(
            UserId.generate(), Email.of("demo@example.com"), "hash", Role.STUDENT, UserStatus.ACTIVE,
            created, created, 1L, null, true
        );
        found(demo);

        assertThatThrownBy(() -> useCase.updateProfile(command(demo, "Grace", "Hopper")))
            .isInstanceOf(DemoUserProfileNotEditableException.class)
            .hasFieldOrPropertyWithValue("errorCode", "USER_IS_DEMO");
        verifyNoInteractions(userRepository, userAuditRepository);
    }

    @Test
    void invalid_names_are_rejected_without_save_nor_audit() {
        User target = userNamed("Ada", "Lovelace");
        found(target);
        when(clock.now()).thenReturn(FIXED_NOW);

        assertThatThrownBy(() -> useCase.updateProfile(command(target, "  ", "Hopper")))
            .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(userRepository, userAuditRepository);
    }
}
