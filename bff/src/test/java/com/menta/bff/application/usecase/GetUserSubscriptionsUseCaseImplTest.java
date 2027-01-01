package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.SubscriptionHistoryEntry.Status;
import com.menta.bff.application.dto.SubscriptionHistoryEntry.Type;
import com.menta.bff.application.dto.UserSubscription;
import com.menta.bff.application.port.out.AdminBillingApiClient;
import com.menta.bff.application.port.out.AdminBillingApiClient.ServiceUnavailableException;
import com.menta.bff.application.port.out.AdminBillingApiClient.SubscriptionRefusalException;
import com.menta.bff.application.usecase.UserSubscriptionLookup.Outcome;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("GetUserSubscriptionsUseCaseImpl")
class GetUserSubscriptionsUseCaseImplTest {

    private static final String TOKEN = "access-token";
    private static final String USER_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String SUB_ID = "7a1b2c3d-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String PLAN_ID = "1b2c3d4e-1d2a-4e3b-9c4d-5b6f7c8e9f00";
    private static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");
    // 02:30 UTC is still the previous day in Buenos Aires.
    private static final Instant START = Instant.parse("2026-12-01T02:30:00Z");
    private static final Instant END = Instant.parse("2026-12-08T02:30:00Z");

    private AdminBillingApiClient client;
    private GetUserSubscriptionsUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        client = mock(AdminBillingApiClient.class);
        useCase = new GetUserSubscriptionsUseCaseImpl(client, ZONE);
    }

    private static UserSubscription subscription(String id, String planName, Type type, Status status,
            boolean cancellable) {
        boolean pending = status == Status.PENDING;
        return new UserSubscription(id, PLAN_ID, planName, type, status, pending ? null : START, pending ? null : END,
                cancellable);
    }

    @Test
    @DisplayName("words each subscription in order: plan, type, status, days in the academy's zone")
    void wordsEachSubscription() {
        when(client.listUserSubscriptions(TOKEN, USER_ID)).thenReturn(List.of(
                subscription(SUB_ID, "Plan Mensual", Type.TRIAL, Status.ACTIVE, true),
                subscription("s-2", null, Type.PAID, Status.PENDING, false),
                subscription("s-3", " ", Type.UNKNOWN, Status.CANCELLED, false)));

        UserSubscriptionsView view = useCase.execute(TOKEN, " " + USER_ID.toUpperCase() + " ");

        assertThat(view.unavailable()).isFalse();
        assertThat(view.rows()).extracting(UserSubscriptionsView.Row::id).containsExactly(SUB_ID, "s-2", "s-3");
        UserSubscriptionsView.Row active = view.rows().get(0);
        assertThat(active.planName()).isEqualTo("Plan Mensual");
        assertThat(active.typeLabel()).isEqualTo("Prueba");
        assertThat(active.statusLabel()).isEqualTo("Activa");
        assertThat(active.tone()).isEqualTo(BadgeTone.SUCCESS);
        assertThat(active.startDate()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(active.startLabel()).isEqualTo("30 de noviembre de 2026");
        assertThat(active.endDate()).isEqualTo(LocalDate.of(2026, 12, 7));
        assertThat(active.endLabel()).isEqualTo("7 de diciembre de 2026");
        assertThat(active.cancellable()).isTrue();
        UserSubscriptionsView.Row pending = view.rows().get(1);
        assertThat(pending.planName()).isEqualTo(GetUserSubscriptionsUseCaseImpl.NO_PLAN);
        assertThat(pending.typeLabel()).isEqualTo("Paga");
        assertThat(pending.startDate()).isNull();
        assertThat(pending.startLabel()).isEqualTo(GetUserSubscriptionsUseCaseImpl.NO_DATE);
        assertThat(pending.endLabel()).isEqualTo(GetUserSubscriptionsUseCaseImpl.NO_DATE);
        assertThat(view.rows().get(2).planName()).isEqualTo(GetUserSubscriptionsUseCaseImpl.NO_PLAN);
        assertThat(view.rows().get(2).typeLabel()).isEqualTo("Tipo desconocido");
        assertThat(view.blocksNewSubscription()).isTrue();
    }

    @Test
    @DisplayName("only a pending or active subscription blocks a new trial")
    void blocksNewSubscription() {
        when(client.listUserSubscriptions(TOKEN, USER_ID)).thenReturn(List.of(
                subscription("s-1", "Plan", Type.TRIAL, Status.CANCELLED, false),
                subscription("s-2", "Plan", Type.PAID, Status.EXPIRED, false)));

        assertThat(useCase.execute(TOKEN, USER_ID).blocksNewSubscription()).isFalse();

        when(client.listUserSubscriptions(TOKEN, USER_ID)).thenReturn(List.of(
                subscription("s-1", "Plan", Type.PAID, Status.PENDING, false)));
        assertThat(useCase.execute(TOKEN, USER_ID).blocksNewSubscription()).isTrue();
    }

    @Test
    @DisplayName("an account without subscriptions is an empty, available list")
    void empty() {
        when(client.listUserSubscriptions(TOKEN, USER_ID)).thenReturn(List.of());

        UserSubscriptionsView view = useCase.execute(TOKEN, USER_ID);

        assertThat(view.rows()).isEmpty();
        assertThat(view.unavailable()).isFalse();
    }

    @Test
    @DisplayName("a failure of the API is unavailable, never an empty list")
    void failures() {
        when(client.listUserSubscriptions(TOKEN, USER_ID)).thenThrow(new ServiceUnavailableException("down"));
        assertThat(useCase.execute(TOKEN, USER_ID).unavailable()).isTrue();

        doThrow(new SubscriptionRefusalException(SubscriptionRefusalException.Code.INVALID_REQUEST))
                .when(client).listUserSubscriptions(TOKEN, USER_ID);
        assertThat(useCase.execute(TOKEN, USER_ID).unavailable()).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    @DisplayName("without a token nothing is asked and the list is unavailable")
    void noToken(String token) {
        assertThat(useCase.execute(token, USER_ID).unavailable()).isTrue();
        verifyNoInteractions(client);
    }

    @Test
    @DisplayName("an account id that is not a UUID asks nothing")
    void malformedAccount() {
        assertThat(useCase.execute(TOKEN, "not-a-uuid").unavailable()).isTrue();
        assertThat(useCase.find(TOKEN, "not-a-uuid", SUB_ID).outcome()).isEqualTo(Outcome.NOT_FOUND);
        assertThat(useCase.find(TOKEN, USER_ID, "../x").outcome()).isEqualTo(Outcome.NOT_FOUND);
        verifyNoInteractions(client);
    }

    @Test
    @DisplayName("find returns an active subscription of the account, whatever the case of its id")
    void findsACancellableSubscription() {
        when(client.listUserSubscriptions(TOKEN, USER_ID)).thenReturn(List.of(
                subscription(SUB_ID, "Plan Mensual", Type.TRIAL, Status.ACTIVE, true)));

        UserSubscriptionLookup lookup = useCase.find(TOKEN, USER_ID, SUB_ID.toUpperCase());

        assertThat(lookup.outcome()).isEqualTo(Outcome.FOUND);
        assertThat(lookup.row().planName()).isEqualTo("Plan Mensual");
    }

    @Test
    @DisplayName("find tells a subscription that is no longer active from one the account does not have")
    void findOutcomes() {
        when(client.listUserSubscriptions(TOKEN, USER_ID)).thenReturn(List.of(
                subscription(SUB_ID, "Plan", Type.TRIAL, Status.CANCELLED, false)));

        assertThat(useCase.find(TOKEN, USER_ID, SUB_ID).outcome()).isEqualTo(Outcome.NOT_CANCELLABLE);
        assertThat(useCase.find(TOKEN, USER_ID, PLAN_ID).outcome()).isEqualTo(Outcome.NOT_FOUND);

        when(client.listUserSubscriptions(TOKEN, USER_ID)).thenThrow(new ServiceUnavailableException("down"));
        assertThat(useCase.find(TOKEN, USER_ID, SUB_ID).outcome()).isEqualTo(Outcome.UNAVAILABLE);
    }
}
