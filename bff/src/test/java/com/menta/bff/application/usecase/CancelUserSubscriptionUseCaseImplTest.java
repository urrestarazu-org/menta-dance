package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.SubscriptionHistoryEntry.Status;
import com.menta.bff.application.dto.SubscriptionHistoryEntry.Type;
import com.menta.bff.application.dto.UserSubscription;
import com.menta.bff.application.port.out.AdminBillingApiClient;
import com.menta.bff.application.port.out.AdminBillingApiClient.ServiceUnavailableException;
import com.menta.bff.application.port.out.AdminBillingApiClient.SubscriptionRefusalException;
import com.menta.bff.application.port.out.AdminBillingApiClient.SubscriptionRefusalException.Code;
import com.menta.bff.application.usecase.CancelUserSubscriptionResult.Outcome;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("CancelUserSubscriptionUseCaseImpl")
class CancelUserSubscriptionUseCaseImplTest {

    private static final String TOKEN = "access-token";
    private static final String USER_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String SUB_ID = "7a1b2c3d-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final Instant END = Instant.parse("2026-12-08T02:30:00Z");

    private AdminBillingApiClient client;
    private CancelUserSubscriptionUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        client = mock(AdminBillingApiClient.class);
        useCase = new CancelUserSubscriptionUseCaseImpl(client, ZONE);
    }

    private static UserSubscription subscription(String id, Status status) {
        return new UserSubscription(id, "plan-1", "Plan", Type.TRIAL, status, END.minusSeconds(86_400), END,
                status == Status.ACTIVE);
    }

    @Test
    @DisplayName("cancels an active subscription of the account with the trimmed reason and words the last day")
    void cancels() {
        when(client.listUserSubscriptions(TOKEN, USER_ID)).thenReturn(List.of(subscription(SUB_ID, Status.ACTIVE)));
        when(client.cancelSubscription(TOKEN, SUB_ID, "Pedido del alumno")).thenReturn(END);

        CancelUserSubscriptionResult result =
                useCase.execute(TOKEN, USER_ID.toUpperCase(), " " + SUB_ID.toUpperCase(), " Pedido del alumno ");

        assertThat(result.outcome()).isEqualTo(Outcome.CANCELLED);
        assertThat(result.accessEndsLabel()).isEqualTo("7 de diciembre de 2026");
        verify(client).cancelSubscription(TOKEN, SUB_ID, "Pedido del alumno");
    }

    @Test
    @DisplayName("a subscription that is not the account's, or no longer active, is not cancelled")
    void notTheAccountsOrNotActive() {
        when(client.listUserSubscriptions(TOKEN, USER_ID)).thenReturn(List.of(
                subscription("8a1b2c3d-1d2a-4e3b-9c4d-0a1b2c3d4e5f", Status.ACTIVE)));
        assertThat(useCase.execute(TOKEN, USER_ID, SUB_ID, "Motivo").outcome()).isEqualTo(Outcome.NOT_CANCELLABLE);

        when(client.listUserSubscriptions(TOKEN, USER_ID)).thenReturn(List.of(subscription(SUB_ID, Status.CANCELLED)));
        assertThat(useCase.execute(TOKEN, USER_ID, SUB_ID, "Motivo").outcome()).isEqualTo(Outcome.NOT_CANCELLABLE);

        verify(client, never()).cancelSubscription(anyString(), anyString(), anyString());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    @DisplayName("a missing token is unavailable and a blank reason invalid, without calling the API")
    void localRefusals(String value) {
        assertThat(useCase.execute(value, USER_ID, SUB_ID, "Motivo").outcome()).isEqualTo(Outcome.UNAVAILABLE);
        assertThat(useCase.execute(TOKEN, USER_ID, SUB_ID, value).outcome()).isEqualTo(Outcome.INVALID);
        verifyNoInteractions(client);
    }

    @Test
    @DisplayName("malformed ids and an overlong reason are refused without calling the API")
    void malformedInput() {
        assertThat(useCase.execute(TOKEN, "x", SUB_ID, "Motivo").outcome()).isEqualTo(Outcome.NOT_CANCELLABLE);
        assertThat(useCase.execute(TOKEN, USER_ID, "a/b", "Motivo").outcome()).isEqualTo(Outcome.NOT_CANCELLABLE);
        assertThat(useCase.execute(TOKEN, USER_ID, SUB_ID, "x".repeat(501)).outcome()).isEqualTo(Outcome.INVALID);
        verifyNoInteractions(client);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
        "SUBSCRIPTION_NOT_FOUND, NOT_CANCELLABLE",
        "SUBSCRIPTION_CONFLICT, CONFLICT",
        "INVALID_REQUEST, INVALID",
        "USER_NOT_FOUND, UNAVAILABLE"
    })
    @DisplayName("each refusal of the API becomes its outcome")
    void refusals(Code code, Outcome outcome) {
        when(client.listUserSubscriptions(TOKEN, USER_ID)).thenReturn(List.of(subscription(SUB_ID, Status.ACTIVE)));
        when(client.cancelSubscription(TOKEN, SUB_ID, "Motivo")).thenThrow(new SubscriptionRefusalException(code));

        assertThat(useCase.execute(TOKEN, USER_ID, SUB_ID, "Motivo").outcome()).isEqualTo(outcome);
    }

    @Test
    @DisplayName("an outage, reading or cancelling, is unavailable")
    void outage() {
        when(client.listUserSubscriptions(TOKEN, USER_ID)).thenThrow(new ServiceUnavailableException("down"));
        assertThat(useCase.execute(TOKEN, USER_ID, SUB_ID, "Motivo").outcome()).isEqualTo(Outcome.UNAVAILABLE);
    }
}
