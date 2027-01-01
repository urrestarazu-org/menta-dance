package com.menta.bff.infrastructure.adapter;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.findAll;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.request;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.menta.bff.application.dto.SubscriptionHistoryEntry;
import com.menta.bff.application.dto.UserSubscription;
import com.menta.bff.application.port.out.AdminBillingApiClient.ServiceUnavailableException;
import com.menta.bff.application.port.out.AdminBillingApiClient.SubscriptionRefusalException;
import com.menta.bff.application.port.out.AdminBillingApiClient.SubscriptionRefusalException.Code;
import com.menta.bff.infrastructure.config.BillingApiProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.reactive.function.client.WebClient;

/** The subscription calls of {@link AdminBillingApiAdapter} (#371), against a stubbed Billing API. */
@WireMockTest
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("AdminBillingApiAdapter subscriptions")
class AdminBillingApiAdapterSubscriptionsTest {

    private static final String USER_ID = "0a1b2c3d-1d2a-4e3b-9c4d-5b6f7c8e9f00";
    private static final String PLAN_ID = "1b2c3d4e-1d2a-4e3b-9c4d-5b6f7c8e9f00";
    private static final String SUBSCRIPTION_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String LIST = "/api/v1/admin/billing/subscriptions";
    private static final String TRIAL = LIST + "/trial";
    private static final String ONE = LIST + "/" + SUBSCRIPTION_ID;
    private static final String TOKEN = "access-token-abc";
    private static final String REASON = "motivo-secreto-del-admin";
    private static final Duration GENEROUS_TIMEOUT = Duration.ofSeconds(10);

    private static final String ITEM_JSON =
            """
            {"subscriptionId": "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f", "planId": "1b2c3d4e-1d2a-4e3b-9c4d-5b6f7c8e9f00",
             "planName": "Plan Mensual", "type": "TRIAL", "status": "ACTIVE", "startDate": "2026-12-01T12:00:00Z",
             "endDate": "2026-12-08T12:00:00Z", "cancellable": true}
            """;
    private static final String TRIAL_JSON =
            """
            {"subscriptionId": "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f", "userId": "0a1b2c3d-1d2a-4e3b-9c4d-5b6f7c8e9f00",
             "planId": "1b2c3d4e-1d2a-4e3b-9c4d-5b6f7c8e9f00", "type": "TRIAL", "status": "ACTIVE",
             "startDate": "2026-12-01T12:00:00Z", "endDate": "2026-12-08T12:00:00Z", "days": 7}
            """;
    private static final String CANCEL_JSON =
            """
            {"subscriptionId": "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f", "status": "CANCELLED",
             "accessEndsAt": "2026-12-08T12:00:00Z", "cancellationPolicy": "Política"}
            """;

    private AdminBillingApiAdapter adapter;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wireMock) {
        adapter = adapterWith(wireMock, GENEROUS_TIMEOUT);
    }

    private static AdminBillingApiAdapter adapterWith(WireMockRuntimeInfo wireMock, Duration timeout) {
        BillingApiProperties properties = new BillingApiProperties();
        properties.setBaseUrl(wireMock.getHttpBaseUrl());
        properties.setTimeout(timeout);
        return new AdminBillingApiAdapter(WebClient.builder().baseUrl(wireMock.getHttpBaseUrl()).build(), properties);
    }

    private static void stub(String method, String path, int status, String body) {
        stubFor(request(method, urlPathEqualTo(path)).willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", "application/json").withBody(body)));
    }

    private static String problem(int status, String code) {
        return ("{\"type\":\"https://menta.dance/problems/x\",\"status\":%d,\"detail\":\"secret detail\","
                + "\"code\":\"%s\"}").formatted(status, code);
    }

    private record Operation(String name, String method, String path, int okStatus, String okBody,
            Consumer<AdminBillingApiAdapter> call) {
        @Override
        public String toString() {
            return name;
        }
    }

    private static List<Operation> operations() {
        return List.of(
                new Operation("listUserSubscriptions", "GET", LIST, 200, "[" + ITEM_JSON + "]",
                        a -> a.listUserSubscriptions(TOKEN, USER_ID)),
                new Operation("assignTrialSubscription", "POST", TRIAL, 201, TRIAL_JSON,
                        a -> a.assignTrialSubscription(TOKEN, USER_ID, PLAN_ID, 7, REASON)),
                new Operation("cancelSubscription", "DELETE", ONE, 200, CANCEL_JSON,
                        a -> a.cancelSubscription(TOKEN, SUBSCRIPTION_ID, REASON)));
    }

    static Stream<Arguments> everyOperation() {
        return operations().stream().map(Arguments::of);
    }

    static Stream<Arguments> everyOperationAndCode() {
        return operations().stream().flatMap(operation -> Stream.of(Code.values())
                .map(code -> Arguments.of(operation, code)));
    }

    private static int statusOf(Code code) {
        return switch (code) {
            case INVALID_REQUEST -> 400;
            case USER_NOT_FOUND, SUBSCRIPTION_NOT_FOUND -> 404;
            case SUBSCRIPTION_ALREADY_ACTIVE, SUBSCRIPTION_CONFLICT -> 409;
            case PLAN_NOT_AVAILABLE, TRIAL_DURATION_EXCEEDED -> 422;
        };
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("everyOperation")
    @DisplayName("every call sends the bearer token only in Authorization, and its success status succeeds")
    void sendsTheBearerTokenOnlyInTheHeader(Operation operation) {
        stub(operation.method(), operation.path(), operation.okStatus(), operation.okBody());

        operation.call().accept(adapter);

        verify(anyRequestedFor(urlPathEqualTo(operation.path()))
                .withHeader("Authorization", equalTo("Bearer " + TOKEN)));
        assertThat(findAll(anyRequestedFor(anyUrl()))).singleElement().satisfies(sent -> {
            assertThat(sent.getUrl()).doesNotContain(TOKEN);
            assertThat(sent.getBodyAsString()).doesNotContain(TOKEN);
        });
    }

    @ParameterizedTest(name = "{0} refused with {1}")
    @MethodSource("everyOperationAndCode")
    @DisplayName("an expected code in a 400, 404, 409 or 422 is a typed failure, with nothing of the reply in it")
    void typedRefusals(Operation operation, Code code) {
        int status = statusOf(code);
        stub(operation.method(), operation.path(), status, problem(status, code.name()));

        assertThatThrownBy(() -> operation.call().accept(adapter))
                .isInstanceOfSatisfying(SubscriptionRefusalException.class,
                        e -> assertThat(e.getCode()).isEqualTo(code))
                .hasMessageNotContaining("secret")
                .hasMessageNotContaining(TOKEN)
                .hasMessageNotContaining(REASON)
                .hasMessageNotContaining(USER_ID);
    }

    static Stream<Arguments> unexpectedAnswers() {
        return operations().stream().flatMap(operation -> Stream.of(
                Arguments.of(operation, operation.okStatus() == 200 ? 201 : 200, operation.okBody()),
                Arguments.of(operation, 204, ""),
                Arguments.of(operation, 401, problem(401, "UNAUTHENTICATED")),
                Arguments.of(operation, 403, problem(403, "ACCESS_DENIED")),
                Arguments.of(operation, 500, problem(500, "INTERNAL")),
                Arguments.of(operation, 503, "<html>down</html>"),
                Arguments.of(operation, 400, problem(400, "SOMETHING_NEW")),
                Arguments.of(operation, 404, "{\"detail\":\"secret detail\"}"),
                Arguments.of(operation, 409, ""),
                Arguments.of(operation, 422, "<html>no</html>")));
    }

    @ParameterizedTest(name = "[{index}] {0} answered {1}")
    @MethodSource("unexpectedAnswers")
    @DisplayName("everything unexpected is unavailable, with nothing of the reply, the token or the reason in it")
    void unexpectedIsUnavailable(Operation operation, int status, String body, CapturedOutput output) {
        stub(operation.method(), operation.path(), status, body);

        assertThatThrownBy(() -> operation.call().accept(adapter))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageNotContaining("secret")
                .hasMessageNotContaining(TOKEN)
                .hasMessageNotContaining(REASON);
        assertThat(output.getAll()).doesNotContain(TOKEN).doesNotContain(REASON);
    }

    @Test
    @DisplayName("a dropped connection and a response slower than the timeout are unavailable, and log neither "
            + "the token nor the reason")
    void transportErrorsAndTimeout(WireMockRuntimeInfo wireMock, CapturedOutput output) {
        stubFor(request("POST", urlPathEqualTo(TRIAL))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
        assertThatThrownBy(() -> adapter.assignTrialSubscription(TOKEN, USER_ID, PLAN_ID, 7, REASON))
                .isInstanceOf(ServiceUnavailableException.class);

        stubFor(request("POST", urlPathEqualTo(TRIAL)).willReturn(aResponse().withStatus(201)
                .withHeader("Content-Type", "application/json").withBody(TRIAL_JSON).withFixedDelay(2_000)));
        assertThatThrownBy(() -> adapterWith(wireMock, Duration.ofMillis(300))
                .assignTrialSubscription(TOKEN, USER_ID, PLAN_ID, 7, REASON))
                .isInstanceOf(ServiceUnavailableException.class);

        stubFor(request("DELETE", urlPathEqualTo(ONE)).willReturn(aResponse().withFault(Fault.EMPTY_RESPONSE)));
        assertThatThrownBy(() -> adapter.cancelSubscription(TOKEN, SUBSCRIPTION_ID, REASON))
                .isInstanceOf(ServiceUnavailableException.class);

        assertThat(output.getAll()).doesNotContain(TOKEN).doesNotContain(REASON);
    }

    // ---- what each call sends and returns ----

    @Test
    @DisplayName("listUserSubscriptions sends the account as the userId parameter and maps every field")
    void listUserSubscriptions() {
        stub("GET", LIST, 200, "[" + ITEM_JSON + ", " + ITEM_JSON.replace("\"planName\": \"Plan Mensual\"",
                "\"planName\": null").replace("\"ACTIVE\"", "\"PENDING\"").replace("\"TRIAL\"", "\"PAID\"")
                .replace("\"2026-12-01T12:00:00Z\"", "null").replace("\"2026-12-08T12:00:00Z\"", "null")
                .replace("true", "false") + "]");

        List<UserSubscription> subscriptions = adapter.listUserSubscriptions(TOKEN, USER_ID);

        assertThat(subscriptions).containsExactly(
                new UserSubscription(SUBSCRIPTION_ID, PLAN_ID, "Plan Mensual", SubscriptionHistoryEntry.Type.TRIAL,
                        SubscriptionHistoryEntry.Status.ACTIVE, Instant.parse("2026-12-01T12:00:00Z"),
                        Instant.parse("2026-12-08T12:00:00Z"), true),
                new UserSubscription(SUBSCRIPTION_ID, PLAN_ID, null, SubscriptionHistoryEntry.Type.PAID,
                        SubscriptionHistoryEntry.Status.PENDING, null, null, false));
        verify(getRequestedFor(urlPathEqualTo(LIST)).withQueryParam("userId", equalTo(USER_ID)));
    }

    @Test
    @DisplayName("an empty list stays empty, and a type or status this BFF does not know reads as UNKNOWN")
    void emptyListAndUnknownValues() {
        stub("GET", LIST, 200, "[]");
        assertThat(adapter.listUserSubscriptions(TOKEN, USER_ID)).isEmpty();

        stub("GET", LIST, 200, "[" + ITEM_JSON.replace("\"TRIAL\"", "\"GIFT\"").replace("\"ACTIVE\"", "\"PAUSED\"")
                + "]");
        assertThat(adapter.listUserSubscriptions(TOKEN, USER_ID)).singleElement().satisfies(item -> {
            assertThat(item.type()).isEqualTo(SubscriptionHistoryEntry.Type.UNKNOWN);
            assertThat(item.status()).isEqualTo(SubscriptionHistoryEntry.Status.UNKNOWN);
        });
    }

    static Stream<Arguments> requiredItemFields() {
        return Stream.of("subscriptionId", "planId", "type", "status", "cancellable").map(Arguments::of);
    }

    @ParameterizedTest(name = "without {0}")
    @MethodSource("requiredItemFields")
    @DisplayName("an item without a field the BFF needs, or an unusable body, makes the whole list unavailable")
    void incompleteList(String field) {
        stub("GET", LIST, 200, "[" + ITEM_JSON.replaceAll("\"" + field + "\": [^,}]+", "\"" + field + "\": null")
                + "]");
        assertThatThrownBy(() -> adapter.listUserSubscriptions(TOKEN, USER_ID))
                .isInstanceOf(ServiceUnavailableException.class);

        for (String body : List.of("", "{}", "<html>no</html>", "[null]")) {
            stub("GET", LIST, 200, body);
            assertThatThrownBy(() -> adapter.listUserSubscriptions(TOKEN, USER_ID)).as(body)
                    .isInstanceOf(ServiceUnavailableException.class);
        }
    }

    @Test
    @DisplayName("assignTrialSubscription posts the account, plan, days and reason and returns the end date")
    void assignTrialSubscription() {
        stub("POST", TRIAL, 201, TRIAL_JSON);

        Instant end = adapter.assignTrialSubscription(TOKEN, USER_ID, PLAN_ID, 7, REASON);

        assertThat(end).isEqualTo(Instant.parse("2026-12-08T12:00:00Z"));
        verify(postRequestedFor(urlPathEqualTo(TRIAL))
                .withHeader("Content-Type", equalTo("application/json"))
                .withRequestBody(equalToJson("{\"userId\": \"%s\", \"planId\": \"%s\", \"reason\": \"%s\", \"days\": 7}"
                        .formatted(USER_ID, PLAN_ID, REASON), false, false)));
    }

    @Test
    @DisplayName("a trial grant answered without an end date is unavailable")
    void trialWithoutEndDate() {
        stub("POST", TRIAL, 201, "{\"subscriptionId\": \"x\"}");

        assertThatThrownBy(() -> adapter.assignTrialSubscription(TOKEN, USER_ID, PLAN_ID, 7, REASON))
                .isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    @DisplayName("the API's refusal of a trial longer than its maximum (422 TRIAL_DURATION_EXCEEDED) is typed")
    void trialDurationExceeded() {
        stub("POST", TRIAL, 422, "{\"type\":\"https://menta.dance/problems/trial_duration_exceeded\","
                + "\"title\":\"Unprocessable Entity\",\"status\":422,"
                + "\"detail\":\"La prueba puede durar entre 1 y 180 días.\",\"code\":\"TRIAL_DURATION_EXCEEDED\","
                + "\"maxDays\":180}");

        assertThatThrownBy(() -> adapter.assignTrialSubscription(TOKEN, USER_ID, PLAN_ID, 181, REASON))
                .isInstanceOfSatisfying(SubscriptionRefusalException.class,
                        e -> assertThat(e.getCode()).isEqualTo(Code.TRIAL_DURATION_EXCEEDED));
    }

    @Test
    @DisplayName("cancelSubscription is a DELETE with the reason as JSON and returns when the access ends")
    void cancelSubscription() {
        stub("DELETE", ONE, 200, CANCEL_JSON);

        Instant accessEndsAt = adapter.cancelSubscription(TOKEN, SUBSCRIPTION_ID, REASON);

        assertThat(accessEndsAt).isEqualTo(Instant.parse("2026-12-08T12:00:00Z"));
        verify(deleteRequestedFor(urlPathEqualTo(ONE))
                .withHeader("Content-Type", equalTo("application/json"))
                .withRequestBody(equalToJson("{\"reason\": \"" + REASON + "\"}", false, false)));
    }

    @Test
    @DisplayName("a cancellation answered without accessEndsAt is unavailable")
    void cancellationWithoutEnd() {
        stub("DELETE", ONE, 200, "{\"status\": \"CANCELLED\"}");

        assertThatThrownBy(() -> adapter.cancelSubscription(TOKEN, SUBSCRIPTION_ID, REASON))
                .isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    @DisplayName("a payment call still treats a 422 as unavailable, not as a subscription refusal")
    void paymentRefusalsAreUnchanged() {
        stub("POST", "/api/v1/admin/billing/payments/" + SUBSCRIPTION_ID + "/approve", 422,
                problem(422, "PLAN_NOT_AVAILABLE"));

        assertThatThrownBy(() -> adapter.approvePayment(TOKEN, SUBSCRIPTION_ID))
                .isInstanceOf(ServiceUnavailableException.class);
    }
}
