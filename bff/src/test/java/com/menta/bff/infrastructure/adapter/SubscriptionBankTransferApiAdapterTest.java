package com.menta.bff.infrastructure.adapter;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.menta.bff.application.dto.BankTransferPayment;
import com.menta.bff.application.port.out.BillingApiClient;
import com.menta.bff.application.port.out.SubscriptionApiClient;
import com.menta.bff.infrastructure.config.BillingApiProperties;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * {@code POST /api/v1/billing/subscriptions} with {@code BANK_TRANSFER} through
 * {@link SubscriptionApiAdapter} (#362).
 */
@WireMockTest
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("SubscriptionApiAdapter bank transfer")
class SubscriptionBankTransferApiAdapterTest {

    private static final String SUBSCRIPTIONS = "/api/v1/billing/subscriptions";
    private static final String PLAN_ID = "00000000-0000-0000-0000-0000000000c1";
    private static final String PAYMENT_ID = "00000000-0000-0000-0000-0000000000a1";
    private static final String TOKEN = "access-token-abc";

    private static final String TRANSFER_BODY =
            """
            {"subscriptionId": "s-1", "paymentId": "%s", "planId": "%s", "status": "PENDING",
             "providerPreferenceId": null, "externalReference": "SUB-%s", "checkoutUrl": null,
             "overlapNotice": null,
             "bankTransferInstructions": {"cbu": "0000003100010000000001", "alias": "menta.dance",
               "holder": "Menta Dance SRL", "cuit": "30-12345678-9",
               "amount": {"amount": 4999.50, "currency": "ARS"}, "reference": "SUB-%s"}}
            """.formatted(PAYMENT_ID, PLAN_ID, PAYMENT_ID, PAYMENT_ID);

    private SubscriptionApiAdapter adapter;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wireMock) {
        adapter = adapterWith(wireMock, Duration.ofSeconds(1));
    }

    private static SubscriptionApiAdapter adapterWith(WireMockRuntimeInfo wireMock, Duration timeout) {
        BillingApiProperties properties = new BillingApiProperties();
        properties.setBaseUrl(wireMock.getHttpBaseUrl());
        properties.setTimeout(timeout);
        return new SubscriptionApiAdapter(WebClient.builder().baseUrl(wireMock.getHttpBaseUrl()).build(),
                properties);
    }

    private static void stubAnswer(int status, String body) {
        stubFor(post(urlEqualTo(SUBSCRIPTIONS)).willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", status < 300 ? "application/json" : "application/problem+json")
                .withBody(body)));
    }

    private static void stubProblem(int status, String code) {
        stubAnswer(status, "{\"status\":" + status + ",\"code\":\"" + code + "\"}");
    }

    @Test
    @DisplayName("asks for BANK_TRANSFER with the bearer token and maps the instructions and their amount")
    void createsTheTransfer() {
        stubAnswer(201, TRANSFER_BODY);

        BankTransferPayment transfer = adapter.createBankTransferSubscription(TOKEN, PLAN_ID, "key-1-transfer");

        assertThat(transfer).isEqualTo(new BankTransferPayment(PAYMENT_ID, "0000003100010000000001",
                "menta.dance", "Menta Dance SRL", "30-12345678-9", new BigDecimal("4999.50"), "ARS",
                "SUB-" + PAYMENT_ID));
        verify(postRequestedFor(urlEqualTo(SUBSCRIPTIONS))
                .withHeader("Authorization", equalTo("Bearer " + TOKEN))
                .withRequestBody(matchingJsonPath("$.planId", equalTo(PLAN_ID)))
                .withRequestBody(matchingJsonPath("$.paymentMethod", equalTo("BANK_TRANSFER")))
                .withRequestBody(matchingJsonPath("$.idempotencyKey", equalTo("key-1-transfer"))));
    }

    @ParameterizedTest(name = "an incomplete transfer answer is unavailable: {0}")
    @ValueSource(strings = {
        "{\"paymentId\": \"p\", \"bankTransferInstructions\": null, \"checkoutUrl\": \"https://pay.example.com\"}",
        "{\"bankTransferInstructions\": {\"cbu\": \"1\", \"amount\": {\"amount\": 1, \"currency\": \"ARS\"}}}",
        "{\"paymentId\": \"p\", \"bankTransferInstructions\": {\"cbu\": \"1\", \"amount\": null}}",
        "{\"paymentId\": \"p\", \"bankTransferInstructions\": {\"cbu\": \"1\", \"amount\": {\"currency\": \"ARS\"}}}",
        "{\"paymentId\": \"p\", \"bankTransferInstructions\": {\"amount\": {\"amount\": 1, \"currency\": \"ARS\"}}}",
        "not json"})
    void incompleteAnswer(String body) {
        stubAnswer(201, body);

        assertThatThrownBy(() -> adapter.createBankTransferSubscription(TOKEN, PLAN_ID, "k"))
                .isInstanceOf(BillingApiClient.ServiceUnavailableException.class);
    }

    @Test
    @DisplayName("an active subscription (409) carries its end date")
    void alreadyActive() {
        stubAnswer(409, "{\"status\":409,\"code\":\"SUBSCRIPTION_ALREADY_ACTIVE\","
                + "\"currentEndDate\":\"2026-12-01T03:00:00Z\"}");

        assertThatThrownBy(() -> adapter.createBankTransferSubscription(TOKEN, PLAN_ID, "k"))
                .isInstanceOfSatisfying(SubscriptionApiClient.SubscriptionAlreadyActiveException.class,
                        e -> assertThat(e.currentEndDate()).isEqualTo(Instant.parse("2026-12-01T03:00:00Z")));
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource({
        "409, SUBSCRIPTION_CONFLICT, SubscriptionConflictException",
        "422, PLAN_NOT_AVAILABLE, PlanNotAvailableException",
        "422, PAYMENT_METHOD_NOT_ACCEPTED, PaymentMethodNotAcceptedException",
        "422, SOMETHING_ELSE, InvalidRequestException",
        "400, INVALID_REQUEST, InvalidRequestException",
        "429, BANK_TRANSFER_RATE_LIMITED, TooManyTransfersException",
        "404, NOT_FOUND, ServiceUnavailableException",
        "401, UNAUTHORIZED, ServiceUnavailableException",
        "500, INTERNAL, ServiceUnavailableException",
        "503, BILLING_DEGRADED, ServiceUnavailableException"})
    void failures(int status, String code, String expected) {
        stubProblem(status, code);

        assertThatThrownBy(() -> adapter.createBankTransferSubscription(TOKEN, PLAN_ID, "k"))
                .satisfies(e -> assertThat(e.getClass().getSimpleName()).isEqualTo(expected))
                .hasMessageNotContaining(code)
                .hasMessageNotContaining(TOKEN);
    }

    @Test
    @DisplayName("the online checkout keeps its mapping: a 422 method refusal or a 429 stay what they were")
    void onlineCheckoutUnchanged() {
        stubProblem(422, "PAYMENT_METHOD_NOT_ACCEPTED");
        assertThatThrownBy(() -> adapter.createSubscriptionCheckout(TOKEN, PLAN_ID, "k"))
                .isInstanceOf(SubscriptionApiClient.InvalidRequestException.class);

        stubProblem(429, "RATE_LIMITED");
        assertThatThrownBy(() -> adapter.createSubscriptionCheckout(TOKEN, PLAN_ID, "k"))
                .isInstanceOf(BillingApiClient.ServiceUnavailableException.class);
    }

    @Test
    @DisplayName("a timeout and a dropped connection are unavailable, and the token never reaches the logs")
    void transportErrors(WireMockRuntimeInfo wireMock, CapturedOutput output) {
        stubFor(post(urlEqualTo(SUBSCRIPTIONS)).willReturn(aResponse().withStatus(201)
                .withHeader("Content-Type", "application/json").withBody(TRANSFER_BODY).withFixedDelay(1000)));
        assertThatThrownBy(() -> adapterWith(wireMock, Duration.ofMillis(100))
                .createBankTransferSubscription(TOKEN, PLAN_ID, "k"))
                .isInstanceOf(BillingApiClient.ServiceUnavailableException.class);

        stubFor(post(urlEqualTo(SUBSCRIPTIONS)).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
        assertThatThrownBy(() -> adapter.createBankTransferSubscription(TOKEN, PLAN_ID, "k"))
                .isInstanceOf(BillingApiClient.ServiceUnavailableException.class)
                .hasMessageNotContaining(TOKEN);

        assertThat(output.getAll()).contains("Billing API")
                .doesNotContain(TOKEN).doesNotContain("Authorization");
    }
}
