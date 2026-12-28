package com.menta.auth.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.auth.application.contract.AuthOutboxEventTypes;
import com.menta.auth.application.dto.AdminPasswordResetCommand;
import com.menta.auth.application.dto.AdminPasswordResetResult;
import com.menta.auth.application.dto.PasswordResetDelivery;
import com.menta.auth.application.dto.PasswordResetKind;
import com.menta.auth.application.port.out.AccountTokenLinkBuilder;
import com.menta.auth.application.port.out.ActivationDeliveryCipher;
import com.menta.auth.application.port.out.ActivationTokenGenerator;
import com.menta.auth.application.port.out.ActivationTokenHasher;
import com.menta.auth.application.port.out.ActivationTokenRepository;
import com.menta.auth.application.port.out.Clock;
import com.menta.auth.application.port.out.DeliveryEnvelope;
import com.menta.auth.application.port.out.OutboxAppender;
import com.menta.auth.application.port.out.PasswordResetDeliveryCipher;
import com.menta.auth.application.port.out.PasswordResetTokenGenerator;
import com.menta.auth.application.port.out.PasswordResetTokenHasher;
import com.menta.auth.application.port.out.PasswordResetTokenRepository;
import com.menta.auth.application.port.out.UserAdminRepository;
import com.menta.auth.application.port.out.UserAuditRepository;
import com.menta.auth.domain.exception.UserIsDemoException;
import com.menta.auth.domain.exception.UserNotEligibleForPasswordResetException;
import com.menta.auth.domain.exception.UserNotFoundException;
import com.menta.auth.domain.model.ActivationToken;
import com.menta.auth.domain.model.PasswordResetToken;
import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.User;
import com.menta.auth.domain.model.UserId;
import com.menta.auth.domain.model.UserStatus;
import com.menta.shared.domain.vo.Email;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * #911: an administrator lets a user choose their own password, by email or with a single-use link. The issuers
 * are real, wired to mocked ports, so these tests also pin what each delivery persists and enqueues.
 */
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class AdminPasswordResetUseCaseImplTest {

    private static final Instant NOW = Instant.parse("2026-12-13T15:00:00Z");
    private static final UUID ACTOR_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final String RAW_RESET = "raw-reset-token-value";
    private static final String RAW_ACTIVATION = "raw-activation-token-value";
    private static final String RESET_LINK = "https://menta.example/restablecer-contrasena/" + RAW_RESET;
    private static final String ACTIVATION_LINK = "https://menta.example/activar/" + RAW_ACTIVATION;
    private static final DeliveryEnvelope ENVELOPE =
        DeliveryEnvelope.of("cipher".getBytes(StandardCharsets.UTF_8), new byte[12], 1);

    @Mock private UserAdminRepository userAdminRepository;
    @Mock private PasswordResetTokenRepository passwordResetTokenRepository;
    @Mock private PasswordResetTokenGenerator passwordResetTokenGenerator;
    @Mock private PasswordResetTokenHasher passwordResetTokenHasher;
    @Mock private PasswordResetDeliveryCipher passwordResetDeliveryCipher;
    @Mock private ActivationTokenRepository activationTokenRepository;
    @Mock private ActivationTokenGenerator activationTokenGenerator;
    @Mock private ActivationTokenHasher activationTokenHasher;
    @Mock private ActivationDeliveryCipher activationDeliveryCipher;
    @Mock private OutboxAppender outboxAppender;
    @Mock private AccountTokenLinkBuilder linkBuilder;
    @Mock private UserAuditRepository userAuditRepository;
    @Mock private Clock clock;

    private AdminPasswordResetUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new AdminPasswordResetUseCaseImpl(
            userAdminRepository,
            passwordResetTokenRepository,
            activationTokenRepository,
            new PasswordResetTokenIssuer(
                passwordResetTokenRepository, passwordResetTokenGenerator, passwordResetTokenHasher,
                passwordResetDeliveryCipher, outboxAppender, Duration.ofHours(1)
            ),
            new ActivationTokenIssuer(
                activationTokenRepository, activationTokenGenerator, activationTokenHasher,
                activationDeliveryCipher, outboxAppender, Duration.ofHours(24)
            ),
            linkBuilder,
            userAuditRepository,
            clock
        );
    }

    private static User user(UserStatus status, boolean demo) {
        Instant created = Instant.parse("2026-01-01T00:00:00Z");
        return User.rehydrate(
            UserId.generate(), Email.of("ada@example.com"), "hash", Role.STUDENT, status, created, created, 1L,
            null, demo
        );
    }

    private User found(UserStatus status) {
        User user = user(status, false);
        when(userAdminRepository.findByIdForUpdate(user.getId())).thenReturn(Optional.of(user));
        return user;
    }

    private static AdminPasswordResetCommand command(User user, PasswordResetDelivery delivery) {
        return new AdminPasswordResetCommand(ACTOR_ID, user.getId().getValue(), delivery);
    }

    private void resetTokenIsGenerated() {
        when(clock.now()).thenReturn(NOW);
        when(passwordResetTokenGenerator.generate()).thenReturn(RAW_RESET);
        when(passwordResetTokenHasher.hash(RAW_RESET)).thenReturn("a".repeat(64));
    }

    private void activationTokenIsGenerated() {
        when(clock.now()).thenReturn(NOW);
        when(activationTokenGenerator.generate()).thenReturn(RAW_ACTIVATION);
        when(activationTokenHasher.hash(RAW_ACTIVATION)).thenReturn("b".repeat(64));
    }

    private void verifyAudit(User user, String value) {
        verify(userAuditRepository).append(
            user.getId(), ACTOR_ID, UserAuditRepository.PASSWORD_RESET_ISSUED, null, value, NOW
        );
    }

    @Nested
    @DisplayName("ACTIVE account: password-reset token")
    class ActiveAccount {

        @Test
        void email_invalidates_the_previous_tokens_stores_the_envelope_and_enqueues_the_reset_email() {
            final User user = found(UserStatus.ACTIVE);
            resetTokenIsGenerated();
            when(passwordResetDeliveryCipher.encrypt("ada@example.com|" + RAW_RESET)).thenReturn(ENVELOPE);
            when(passwordResetTokenRepository.save(any(PasswordResetToken.class), eq(ENVELOPE)))
                .thenAnswer(invocation -> invocation.getArgument(0));

            AdminPasswordResetResult result = useCase.issue(command(user, PasswordResetDelivery.EMAIL));

            assertThat(result).isEqualTo(AdminPasswordResetResult.emailed(
                PasswordResetKind.PASSWORD_RESET, NOW.plus(Duration.ofHours(1))));
            assertThat(result.link()).isNull();
            ArgumentCaptor<PasswordResetToken> saved = ArgumentCaptor.forClass(PasswordResetToken.class);
            InOrder order = inOrder(passwordResetTokenRepository, outboxAppender, userAuditRepository);
            order.verify(passwordResetTokenRepository).invalidateActiveByUserId(user.getId(), NOW);
            order.verify(passwordResetTokenRepository).save(saved.capture(), eq(ENVELOPE));
            order.verify(outboxAppender).append(
                AuthOutboxEventTypes.PASSWORD_RESET_REQUESTED, saved.getValue().getId().toString(),
                "{\"passwordResetTokenId\":\"" + saved.getValue().getId() + "\"}");
            order.verify(userAuditRepository).append(
                user.getId(), ACTOR_ID, UserAuditRepository.PASSWORD_RESET_ISSUED, null, "EMAIL:PASSWORD_RESET", NOW);
            assertThat(saved.getValue().getUserId()).isEqualTo(user.getId());
            assertThat(saved.getValue().getTokenHash()).isEqualTo("a".repeat(64));
            verifyNoInteractions(linkBuilder, activationTokenRepository);
        }

        @Test
        void link_persists_only_the_hash_enqueues_nothing_and_returns_the_link_once(CapturedOutput output) {
            final User user = found(UserStatus.ACTIVE);
            resetTokenIsGenerated();
            when(passwordResetTokenRepository.saveWithoutDelivery(any(PasswordResetToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
            when(linkBuilder.passwordResetLink(RAW_RESET)).thenReturn(RESET_LINK);

            AdminPasswordResetResult result = useCase.issue(command(user, PasswordResetDelivery.LINK));

            assertThat(result).isEqualTo(AdminPasswordResetResult.linked(
                PasswordResetKind.PASSWORD_RESET, NOW.plus(Duration.ofHours(1)), RESET_LINK));
            ArgumentCaptor<PasswordResetToken> saved = ArgumentCaptor.forClass(PasswordResetToken.class);
            InOrder order = inOrder(passwordResetTokenRepository, userAuditRepository);
            order.verify(passwordResetTokenRepository).invalidateActiveByUserId(user.getId(), NOW);
            order.verify(passwordResetTokenRepository).saveWithoutDelivery(saved.capture());
            order.verify(userAuditRepository).append(
                user.getId(), ACTOR_ID, UserAuditRepository.PASSWORD_RESET_ISSUED, null, "LINK:PASSWORD_RESET", NOW);
            assertThat(saved.getValue().getTokenHash()).isEqualTo("a".repeat(64));
            verify(passwordResetTokenRepository, never()).save(any(), any());
            verifyNoInteractions(passwordResetDeliveryCipher, outboxAppender, activationTokenRepository);
            assertThat(output.getAll()).doesNotContain(RAW_RESET);
            assertThat(result.toString()).doesNotContain(RAW_RESET);
        }
    }

    @Nested
    @DisplayName("PENDING_ACTIVATION account: fresh activation token")
    class PendingAccount {

        @Test
        void email_invalidates_the_previous_tokens_and_enqueues_the_activation_email() {
            final User user = found(UserStatus.PENDING_ACTIVATION);
            activationTokenIsGenerated();
            when(activationDeliveryCipher.encrypt("ada@example.com|" + RAW_ACTIVATION)).thenReturn(ENVELOPE);
            when(activationTokenRepository.save(any(ActivationToken.class), eq(ENVELOPE)))
                .thenAnswer(invocation -> invocation.getArgument(0));

            AdminPasswordResetResult result = useCase.issue(command(user, PasswordResetDelivery.EMAIL));

            assertThat(result).isEqualTo(AdminPasswordResetResult.emailed(
                PasswordResetKind.ACTIVATION, NOW.plus(Duration.ofHours(24))));
            ArgumentCaptor<ActivationToken> saved = ArgumentCaptor.forClass(ActivationToken.class);
            InOrder order = inOrder(activationTokenRepository, outboxAppender);
            order.verify(activationTokenRepository).invalidateActiveByUserId(user.getId(), NOW);
            order.verify(activationTokenRepository).save(saved.capture(), eq(ENVELOPE));
            order.verify(outboxAppender).append(
                AuthOutboxEventTypes.ACCOUNT_ACTIVATION_REQUESTED, saved.getValue().getId().toString(),
                "{\"activationTokenId\":\"" + saved.getValue().getId() + "\"}");
            verifyAudit(user, "EMAIL:ACTIVATION");
            verifyNoInteractions(linkBuilder, passwordResetTokenRepository);
        }

        @Test
        void link_persists_only_the_hash_enqueues_nothing_and_returns_the_activation_link(CapturedOutput output) {
            final User user = found(UserStatus.PENDING_ACTIVATION);
            activationTokenIsGenerated();
            when(activationTokenRepository.save(any(ActivationToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
            when(linkBuilder.activationLink(RAW_ACTIVATION)).thenReturn(ACTIVATION_LINK);

            AdminPasswordResetResult result = useCase.issue(command(user, PasswordResetDelivery.LINK));

            assertThat(result).isEqualTo(AdminPasswordResetResult.linked(
                PasswordResetKind.ACTIVATION, NOW.plus(Duration.ofHours(24)), ACTIVATION_LINK));
            ArgumentCaptor<ActivationToken> saved = ArgumentCaptor.forClass(ActivationToken.class);
            InOrder order = inOrder(activationTokenRepository);
            order.verify(activationTokenRepository).invalidateActiveByUserId(user.getId(), NOW);
            order.verify(activationTokenRepository).save(saved.capture());
            assertThat(saved.getValue().getTokenHash()).isEqualTo("b".repeat(64));
            verify(activationTokenRepository, never()).save(any(ActivationToken.class), any(DeliveryEnvelope.class));
            verifyNoInteractions(activationDeliveryCipher, outboxAppender, passwordResetTokenRepository);
            verifyAudit(user, "LINK:ACTIVATION");
            assertThat(output.getAll()).doesNotContain(RAW_ACTIVATION);
        }
    }

    @Nested
    @DisplayName("refusals: nothing issued, nothing audited")
    class Refusals {

        private void verifyNothingIssued() {
            verifyNoInteractions(passwordResetTokenRepository, activationTokenRepository, passwordResetTokenGenerator,
                activationTokenGenerator, outboxAppender, linkBuilder, userAuditRepository);
        }

        @Test
        void an_unknown_user_is_not_found() {
            UUID unknown = UUID.randomUUID();
            when(userAdminRepository.findByIdForUpdate(UserId.of(unknown))).thenReturn(Optional.empty());

            assertThatThrownBy(() -> useCase.issue(
                new AdminPasswordResetCommand(ACTOR_ID, unknown, PasswordResetDelivery.LINK)))
                .isInstanceOf(UserNotFoundException.class);

            verifyNothingIssued();
        }

        @ParameterizedTest
        @EnumSource(PasswordResetDelivery.class)
        void a_demo_account_is_refused_whatever_its_status(PasswordResetDelivery delivery) {
            User demo = user(UserStatus.ACTIVE, true);
            when(userAdminRepository.findByIdForUpdate(demo.getId())).thenReturn(Optional.of(demo));

            assertThatThrownBy(() -> useCase.issue(command(demo, delivery)))
                .isInstanceOf(UserIsDemoException.class)
                .hasFieldOrPropertyWithValue("errorCode", "USER_IS_DEMO");

            verifyNothingIssued();
        }

        @ParameterizedTest
        @EnumSource(value = UserStatus.class, names = {"INACTIVE", "SUSPENDED", "LOCKED"})
        void a_frozen_account_is_refused_with_both_deliveries(UserStatus status) {
            final User user = found(status);
            when(clock.now()).thenReturn(NOW);

            for (PasswordResetDelivery delivery : PasswordResetDelivery.values()) {
                assertThatThrownBy(() -> useCase.issue(command(user, delivery)))
                    .isInstanceOf(UserNotEligibleForPasswordResetException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "USER_NOT_ELIGIBLE_FOR_PASSWORD_RESET");
            }

            verifyNothingIssued();
        }
    }

    @Test
    void an_administrator_may_target_their_own_account() {
        final User self = found(UserStatus.ACTIVE);
        resetTokenIsGenerated();
        when(passwordResetTokenRepository.saveWithoutDelivery(any(PasswordResetToken.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
        when(linkBuilder.passwordResetLink(anyString())).thenReturn(RESET_LINK);

        useCase.issue(new AdminPasswordResetCommand(
            self.getId().getValue(), self.getId().getValue(), PasswordResetDelivery.LINK));

        verify(userAuditRepository).append(eq(self.getId()), eq(self.getId().getValue()),
            eq(UserAuditRepository.PASSWORD_RESET_ISSUED), isNull(), eq("LINK:PASSWORD_RESET"), eq(NOW));
    }
}
