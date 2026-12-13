package com.menta.auth.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.auth.application.dto.AdminUserDetail;
import com.menta.auth.application.dto.AdminUserHistoryEntry;
import com.menta.auth.application.dto.UserAuditEntry;
import com.menta.auth.application.dto.UserSummary;
import com.menta.auth.application.port.out.UserAdminRepository;
import com.menta.auth.application.port.out.UserAuditRepository;
import com.menta.auth.domain.exception.UserNotFoundException;
import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.User;
import com.menta.auth.domain.model.UserId;
import com.menta.auth.domain.model.UserProfile;
import com.menta.auth.domain.model.UserStatus;
import com.menta.auth.domain.repository.UserRepository;
import com.menta.shared.domain.vo.Email;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GetAdminUserDetailUseCaseImplTest {

    private static final Instant CREATED = Instant.parse("2026-10-01T09:30:00Z");
    private static final UUID ADMIN_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID GONE_ID = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");

    @Mock private UserRepository userRepository;
    @Mock private UserAuditRepository userAuditRepository;
    @Mock private UserAdminRepository userAdminRepository;

    private GetAdminUserDetailUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new GetAdminUserDetailUseCaseImpl(userRepository, userAuditRepository, userAdminRepository);
    }

    private static User user(UserStatus status, UserProfile profile, boolean demo, boolean mustSetPassword) {
        return User.rehydrate(UserId.generate(), Email.of("ada@example.com"), "secret-hash", Role.STUDENT, status,
            CREATED, CREATED, 3L, profile, demo, mustSetPassword);
    }

    private User found(User user) {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        return user;
    }

    private static UserProfile profile() {
        return new UserProfile("Ada", "Lovelace", "+5491112345678", LocalDate.of(1990, 1, 1));
    }

    @Test
    void an_account_without_history_reads_its_fields_and_asks_for_no_actor() {
        User user = found(user(UserStatus.ACTIVE, profile(), false, false));
        when(userAuditRepository.findLatestByUserId(user.getId(), 20)).thenReturn(List.of());

        AdminUserDetail detail = useCase.get(user.getId().getValue());

        assertThat(detail).isEqualTo(new AdminUserDetail(user.getId().getValue().toString(), "ada@example.com",
            "Ada", "Lovelace", Role.STUDENT, UserStatus.ACTIVE, false, false, CREATED, List.of()));
        verifyNoInteractions(userAdminRepository);
    }

    @Test
    void the_history_names_the_actors_by_email_and_a_missing_actor_as_null_with_one_lookup() {
        User user = found(user(UserStatus.PENDING_ACTIVATION, null, false, true));
        Instant newest = Instant.parse("2026-12-13T15:00:00Z");
        Instant older = Instant.parse("2026-12-12T15:00:00Z");
        Instant oldest = Instant.parse("2026-12-11T15:00:00Z");
        when(userAuditRepository.findLatestByUserId(user.getId(), AdminUserDetail.HISTORY_LIMIT)).thenReturn(List.of(
            new UserAuditEntry(ADMIN_ID, "PASSWORD_RESET_ISSUED", null, "LINK:ACTIVATION", newest),
            new UserAuditEntry(GONE_ID, "ROLE_CHANGED", "STUDENT", "INSTRUCTOR", older),
            new UserAuditEntry(ADMIN_ID, "USER_CREATED", null, "STUDENT", oldest)));
        when(userAdminRepository.findSummariesByIds(anyCollection())).thenReturn(List.of(new UserSummary(
            ADMIN_ID.toString(), "root@example.com", null, null, Role.ADMIN, UserStatus.ACTIVE, false, CREATED)));

        AdminUserDetail detail = useCase.get(user.getId().getValue());

        assertThat(detail.firstName()).isNull();
        assertThat(detail.lastName()).isNull();
        assertThat(detail.mustSetPassword()).isTrue();
        assertThat(detail.status()).isEqualTo(UserStatus.PENDING_ACTIVATION);
        assertThat(detail.history()).containsExactly(
            new AdminUserHistoryEntry("PASSWORD_RESET_ISSUED", null, "LINK:ACTIVATION", "root@example.com", newest),
            new AdminUserHistoryEntry("ROLE_CHANGED", "STUDENT", "INSTRUCTOR", null, older),
            new AdminUserHistoryEntry("USER_CREATED", null, "STUDENT", "root@example.com", oldest));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Collection<UserId>> ids = ArgumentCaptor.forClass(java.util.Collection.class);
        verify(userAdminRepository).findSummariesByIds(ids.capture());
        assertThat(ids.getValue()).containsExactly(UserId.of(ADMIN_ID), UserId.of(GONE_ID));
    }

    @Test
    void a_demo_account_says_so_and_never_exposes_its_hash() {
        User user = found(user(UserStatus.ACTIVE, null, true, false));
        when(userAuditRepository.findLatestByUserId(user.getId(), 20)).thenReturn(List.of());

        AdminUserDetail detail = useCase.get(user.getId().getValue());

        assertThat(detail.demo()).isTrue();
        assertThat(detail.toString()).doesNotContain("secret-hash");
    }

    @Test
    void an_unknown_user_is_not_found_and_nothing_else_is_read() {
        UUID unknown = UUID.randomUUID();
        when(userRepository.findById(UserId.of(unknown))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.get(unknown)).isInstanceOf(UserNotFoundException.class);

        verify(userAuditRepository, never()).findLatestByUserId(UserId.of(unknown), 20);
        verifyNoInteractions(userAdminRepository);
    }

    @Test
    void the_detail_keeps_its_own_copy_of_the_history() {
        java.util.ArrayList<AdminUserHistoryEntry> history = new java.util.ArrayList<>();
        AdminUserDetail detail = new AdminUserDetail("id", "a@example.com", null, null, Role.ADMIN,
            UserStatus.ACTIVE, false, false, CREATED, history);
        history.add(new AdminUserHistoryEntry("ROLE_CHANGED", "A", "B", null, CREATED));

        assertThat(detail.history()).isEmpty();
    }
}
