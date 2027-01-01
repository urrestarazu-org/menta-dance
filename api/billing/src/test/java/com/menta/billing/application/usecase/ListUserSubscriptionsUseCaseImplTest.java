package com.menta.billing.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.billing.application.dto.SubscriptionHistoryEntry;
import com.menta.billing.application.dto.UserSubscriptionEntry;
import com.menta.billing.application.port.out.PlanRepository;
import com.menta.billing.application.port.out.SubscriptionRepository;
import com.menta.billing.domain.exception.UserNotFoundException;
import com.menta.billing.domain.model.Money;
import com.menta.billing.domain.model.PaymentMethod;
import com.menta.billing.domain.model.Plan;
import com.menta.billing.domain.model.PlanId;
import com.menta.billing.domain.model.PlanStatus;
import com.menta.billing.domain.model.SubscriptionStatus;
import com.menta.billing.domain.model.SubscriptionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** US-BILLING-012 (#371): an admin reads another user's full subscription history. */
class ListUserSubscriptionsUseCaseImplTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final long DAY = 86_400;

    private SubscriptionRepository subscriptionRepository;
    private PlanRepository planRepository;
    private ListUserSubscriptionsUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        subscriptionRepository = mock(SubscriptionRepository.class);
        planRepository = mock(PlanRepository.class);
        useCase = new ListUserSubscriptionsUseCaseImpl(subscriptionRepository, planRepository);
    }

    private static Plan plan(PlanId planId, String name, PlanStatus status) {
        return new Plan(
            planId, name, "Descripción", Money.of(new BigDecimal("100.00"), "ARS"), 30, false,
            status, "Términos", "Política de cancelación", List.of(), Set.of(PaymentMethod.MERCADO_PAGO)
        );
    }

    private static SubscriptionHistoryEntry entry(
        PlanId planId, SubscriptionStatus status, SubscriptionType type, Instant createdAt
    ) {
        Instant start = status == SubscriptionStatus.PENDING ? null : createdAt;
        Instant end = status == SubscriptionStatus.PENDING ? null : createdAt.plusSeconds(30 * DAY);
        return new SubscriptionHistoryEntry(
            UUID.randomUUID().toString(), planId.toString(), status, start, end, createdAt, type
        );
    }

    @Test
    void returns_every_subscription_newest_first_with_the_plan_name_and_whether_it_can_be_cancelled() {
        UUID userId = UUID.randomUUID();
        PlanId monthly = PlanId.of(UUID.randomUUID());
        PlanId yearly = PlanId.of(UUID.randomUUID());
        SubscriptionHistoryEntry newest = entry(monthly, SubscriptionStatus.ACTIVE, SubscriptionType.TRIAL, NOW);
        SubscriptionHistoryEntry middle =
            entry(yearly, SubscriptionStatus.CANCELLED, SubscriptionType.PAID, NOW.minusSeconds(40 * DAY));
        SubscriptionHistoryEntry oldest =
            entry(monthly, SubscriptionStatus.EXPIRED, SubscriptionType.PAID, NOW.minusSeconds(90 * DAY));
        when(subscriptionRepository.findHistoryByUserId(userId)).thenReturn(List.of(newest, middle, oldest));
        when(planRepository.findById(monthly))
            .thenReturn(Optional.of(plan(monthly, "Plan Mensual", PlanStatus.ACTIVE)));
        when(planRepository.findById(yearly)).thenReturn(Optional.of(plan(yearly, "Plan Anual", PlanStatus.INACTIVE)));

        List<UserSubscriptionEntry> result = useCase.list(userId, true);

        assertThat(result).extracting(UserSubscriptionEntry::subscriptionId)
            .containsExactly(newest.id(), middle.id(), oldest.id());
        assertThat(result).extracting(UserSubscriptionEntry::planName)
            .containsExactly("Plan Mensual", "Plan Anual", "Plan Mensual");
        assertThat(result).extracting(UserSubscriptionEntry::cancellable).containsExactly(true, false, false);
        UserSubscriptionEntry first = result.getFirst();
        assertThat(first.planId()).isEqualTo(monthly.toString());
        assertThat(first.type()).isEqualTo(SubscriptionType.TRIAL);
        assertThat(first.status()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(first.startDate()).isEqualTo(newest.startDate());
        assertThat(first.endDate()).isEqualTo(newest.endDate());
    }

    /** One plan lookup per distinct plan, not per row: a long history must not issue one query per row. */
    @Test
    void resolves_each_distinct_plan_once() {
        UUID userId = UUID.randomUUID();
        PlanId monthly = PlanId.of(UUID.randomUUID());
        when(subscriptionRepository.findHistoryByUserId(userId)).thenReturn(List.of(
            entry(monthly, SubscriptionStatus.ACTIVE, SubscriptionType.TRIAL, NOW),
            entry(monthly, SubscriptionStatus.EXPIRED, SubscriptionType.PAID, NOW.minusSeconds(60 * DAY))
        ));
        when(planRepository.findById(monthly))
            .thenReturn(Optional.of(plan(monthly, "Plan Mensual", PlanStatus.ACTIVE)));

        useCase.list(userId, true);

        verify(planRepository, times(1)).findById(monthly);
    }

    @Test
    void only_an_active_subscription_is_cancellable() {
        UUID userId = UUID.randomUUID();
        PlanId planId = PlanId.of(UUID.randomUUID());
        when(subscriptionRepository.findHistoryByUserId(userId)).thenReturn(List.of(
            entry(planId, SubscriptionStatus.PENDING, SubscriptionType.PAID, NOW),
            entry(planId, SubscriptionStatus.ACTIVE, SubscriptionType.PAID, NOW.minusSeconds(DAY)),
            entry(planId, SubscriptionStatus.CANCELLED, SubscriptionType.TRIAL, NOW.minusSeconds(2 * DAY)),
            entry(planId, SubscriptionStatus.EXPIRED, SubscriptionType.TRIAL, NOW.minusSeconds(3 * DAY))
        ));
        when(planRepository.findById(planId)).thenReturn(Optional.of(plan(planId, "Plan", PlanStatus.ACTIVE)));

        List<UserSubscriptionEntry> result = useCase.list(userId, true);

        assertThat(result).extracting(UserSubscriptionEntry::cancellable).containsExactly(false, true, false, false);
        assertThat(result.getFirst().startDate()).isNull();
        assertThat(result.getFirst().endDate()).isNull();
    }

    /** A plan row that no longer resolves leaves the name empty instead of failing the whole listing. */
    @Test
    void a_plan_that_no_longer_resolves_leaves_the_name_null() {
        UUID userId = UUID.randomUUID();
        PlanId planId = PlanId.of(UUID.randomUUID());
        when(subscriptionRepository.findHistoryByUserId(userId)).thenReturn(List.of(
            entry(planId, SubscriptionStatus.EXPIRED, SubscriptionType.PAID, NOW),
            entry(planId, SubscriptionStatus.EXPIRED, SubscriptionType.PAID, NOW.minusSeconds(60 * DAY))
        ));
        when(planRepository.findById(planId)).thenReturn(Optional.empty());

        List<UserSubscriptionEntry> result = useCase.list(userId, true);

        assertThat(result).extracting(UserSubscriptionEntry::planName).containsExactly(null, null);
        verify(planRepository, times(1)).findById(planId);
    }

    @Test
    void a_user_without_subscriptions_gets_an_empty_list_and_no_plan_lookup() {
        UUID userId = UUID.randomUUID();
        when(subscriptionRepository.findHistoryByUserId(userId)).thenReturn(List.of());

        List<UserSubscriptionEntry> result = useCase.list(userId, true);

        assertThat(result).isEmpty();
        verify(planRepository, never()).findById(any());
    }

    /** Defense in depth: unreachable in production, where the route is already ADMIN-only. */
    @Test
    void a_non_admin_caller_is_rejected_before_any_read() {
        assertThatThrownBy(() -> useCase.list(UUID.randomUUID(), false))
            .isInstanceOf(UserNotFoundException.class);

        verifyNoInteractions(subscriptionRepository, planRepository);
    }
}
