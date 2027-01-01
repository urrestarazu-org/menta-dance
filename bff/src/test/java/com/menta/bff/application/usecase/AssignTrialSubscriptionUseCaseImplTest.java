package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.bff.application.port.out.AdminBillingApiClient;
import com.menta.bff.application.port.out.AdminBillingApiClient.ServiceUnavailableException;
import com.menta.bff.application.port.out.AdminBillingApiClient.SubscriptionRefusalException;
import com.menta.bff.application.port.out.AdminBillingApiClient.SubscriptionRefusalException.Code;
import com.menta.bff.application.usecase.AssignTrialResult.Outcome;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("AssignTrialSubscriptionUseCaseImpl")
class AssignTrialSubscriptionUseCaseImplTest {

    private static final String TOKEN = "access-token";
    private static final String USER_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String PLAN_ID = "1b2c3d4e-1d2a-4e3b-9c4d-5b6f7c8e9f00";
    private static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    private AdminBillingApiClient client;
    private AssignTrialSubscriptionUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        client = mock(AdminBillingApiClient.class);
        useCase = new AssignTrialSubscriptionUseCaseImpl(client, ZONE);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 180})
    @DisplayName("grants the trial with normalized ids and the trimmed reason, and words its end day")
    void grants(int days) {
        when(client.assignTrialSubscription(TOKEN, USER_ID, PLAN_ID, days, "Evaluación"))
                .thenReturn(Instant.parse("2026-12-08T02:30:00Z"));

        AssignTrialResult result = useCase.execute(TOKEN, " " + USER_ID.toUpperCase(), PLAN_ID.toUpperCase() + " ",
                days, "  Evaluación \n");

        assertThat(result.outcome()).isEqualTo(Outcome.ASSIGNED);
        assertThat(result.endLabel()).isEqualTo("7 de diciembre de 2026");
        verify(client).assignTrialSubscription(TOKEN, USER_ID, PLAN_ID, days, "Evaluación");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 181, 365})
    @DisplayName("a duration outside 1 to 180 is refused without calling the API")
    void durationOutOfRange(int days) {
        assertThat(useCase.execute(TOKEN, USER_ID, PLAN_ID, days, "Evaluación").outcome())
                .isEqualTo(Outcome.DURATION_OUT_OF_RANGE);
        verifyNoInteractions(client);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("a missing token is unavailable, a blank reason invalid, both without calling the API")
    void localRefusals(String value) {
        assertThat(useCase.execute(value, USER_ID, PLAN_ID, 7, "Evaluación").outcome()).isEqualTo(Outcome.UNAVAILABLE);
        assertThat(useCase.execute(TOKEN, USER_ID, PLAN_ID, 7, value).outcome()).isEqualTo(Outcome.INVALID);
        verifyNoInteractions(client);
    }

    @Test
    @DisplayName("malformed ids and an overlong reason are refused without calling the API")
    void malformedInput() {
        assertThat(useCase.execute(TOKEN, "not-a-uuid", PLAN_ID, 7, "x").outcome()).isEqualTo(Outcome.USER_NOT_FOUND);
        assertThat(useCase.execute(TOKEN, USER_ID, null, 7, "x").outcome()).isEqualTo(Outcome.PLAN_NOT_AVAILABLE);
        assertThat(useCase.execute(TOKEN, USER_ID, PLAN_ID, 7, "x".repeat(501)).outcome())
                .isEqualTo(Outcome.INVALID);
        verifyNoInteractions(client);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
        "USER_NOT_FOUND, USER_NOT_FOUND",
        "PLAN_NOT_AVAILABLE, PLAN_NOT_AVAILABLE",
        "TRIAL_DURATION_EXCEEDED, DURATION_OUT_OF_RANGE",
        "SUBSCRIPTION_ALREADY_ACTIVE, ALREADY_ACTIVE",
        "SUBSCRIPTION_CONFLICT, CONFLICT",
        "INVALID_REQUEST, INVALID",
        "SUBSCRIPTION_NOT_FOUND, UNAVAILABLE"
    })
    @DisplayName("each refusal of the API becomes its outcome")
    void refusals(Code code, Outcome outcome) {
        when(client.assignTrialSubscription(anyString(), anyString(), anyString(), anyInt(), anyString()))
                .thenThrow(new SubscriptionRefusalException(code));

        assertThat(useCase.execute(TOKEN, USER_ID, PLAN_ID, 7, "Evaluación").outcome()).isEqualTo(outcome);
    }

    @Test
    @DisplayName("an outage is unavailable")
    void outage() {
        when(client.assignTrialSubscription(anyString(), anyString(), anyString(), anyInt(), anyString()))
                .thenThrow(new ServiceUnavailableException("down"));

        assertThat(useCase.execute(TOKEN, USER_ID, PLAN_ID, 7, "Evaluación").outcome())
                .isEqualTo(Outcome.UNAVAILABLE);
    }

    @Test
    @DisplayName("the duration message names the maximum")
    void messageNamesTheMaximum() {
        assertThat(AssignTrialSubscriptionUseCase.TRIAL_DAYS_MESSAGE)
                .isEqualTo("La prueba puede durar entre 1 y 180 días.")
                .contains(String.valueOf(AssignTrialSubscriptionUseCase.MAX_TRIAL_DAYS));
    }
}
