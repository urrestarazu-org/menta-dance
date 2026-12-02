package com.menta.bff.infrastructure.adapter;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.request;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.menta.bff.application.dto.CoursePricingChange;
import com.menta.bff.application.dto.ManagedCoursePricing;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.PricingManagementException;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.PricingManagementException.Code;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.ServiceUnavailableException;
import com.menta.bff.infrastructure.config.BillingApiProperties;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.web.reactive.function.client.WebClient;

@WireMockTest
@DisplayName("PhysicalCoursePricingManagementApiAdapter")
class PhysicalCoursePricingManagementApiAdapterTest {

    private static final String COURSE_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String PATH = "/api/v1/billing/physical/courses/" + COURSE_ID + "/pricing";
    private static final String TOKEN = "access-token-abc";
    private static final String PRICING_JSON =
            """
            {"courseId": "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f", "monthlyPrice": 25000.50, "currency": "ARS",
             "individualSurchargePercent": 20.00, "version": 3, "updatedAt": "2026-11-18T01:00:00Z"}
            """;
    private static final ManagedCoursePricing PRICING = new ManagedCoursePricing(COURSE_ID,
            new BigDecimal("25000.50"), "ARS", new BigDecimal("20.00"), 3, Instant.parse("2026-11-18T01:00:00Z"));
    private static final CoursePricingChange CHANGE =
            new CoursePricingChange(new BigDecimal("25000.50"), new BigDecimal("20"), "Ajuste de noviembre");

    private static final Duration GENEROUS_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration SHORT_TIMEOUT = Duration.ofMillis(300);

    private PhysicalCoursePricingManagementApiAdapter adapter;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wireMock) {
        adapter = adapterWith(wireMock, GENEROUS_TIMEOUT);
    }

    private static PhysicalCoursePricingManagementApiAdapter adapterWith(
            WireMockRuntimeInfo wireMock, Duration timeout) {
        BillingApiProperties properties = new BillingApiProperties();
        properties.setBaseUrl(wireMock.getHttpBaseUrl());
        properties.setTimeout(timeout);
        return new PhysicalCoursePricingManagementApiAdapter(
                WebClient.builder().baseUrl(wireMock.getHttpBaseUrl()).build(), properties);
    }

    private static void stub(String method, int status, String body) {
        stubFor(request(method, urlPathEqualTo(PATH)).willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", "application/json").withBody(body)));
    }

    private static String problem(int status, String code) {
        return ("{\"type\":\"https://menta.dance/problems/x\",\"status\":%d,\"detail\":\"secret detail\","
                + "\"code\":\"%s\"}").formatted(status, code);
    }

    // ---- every call: one operation per row ----

    private record Operation(String name, String method, Consumer<PhysicalCoursePricingManagementApiAdapter> call) {
        @Override
        public String toString() {
            return name;
        }
    }

    private static List<Operation> operations() {
        return List.of(
                new Operation("findPricing", "GET", a -> a.findPricing(TOKEN, COURSE_ID)),
                new Operation("updatePricing", "PUT", a -> a.updatePricing(TOKEN, COURSE_ID, CHANGE)));
    }

    static Stream<Arguments> everyOperation() {
        return operations().stream().map(Arguments::of);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("everyOperation")
    @DisplayName("every call sends the bearer token, and a 200 succeeds")
    void sendsTheBearerToken(Operation operation) {
        stub(operation.method(), 200, PRICING_JSON);

        operation.call().accept(adapter);

        verify(anyRequestedFor(urlPathEqualTo(PATH)).withHeader("Authorization", equalTo("Bearer " + TOKEN)));
    }

    static Stream<Arguments> refusals() {
        return operations().stream().flatMap(operation -> Stream.of(
                Arguments.of(operation, 400, "INVALID_REQUEST", Code.INVALID_REQUEST),
                Arguments.of(operation, 403, "PRICING_NOT_OWNED", Code.COURSE_NOT_OWNED),
                Arguments.of(operation, 404, "PHYSICAL_COURSE_NOT_FOUND", Code.COURSE_NOT_FOUND),
                Arguments.of(operation, 422, "INVALID_INDIVIDUAL_SURCHARGE", Code.INVALID_SURCHARGE)));
    }

    @ParameterizedTest(name = "{0} answered {1} {2}")
    @MethodSource("refusals")
    @DisplayName("an expected code is a typed failure, with nothing of the reply in it")
    void typedRefusals(Operation operation, int status, String wireCode, Code code) {
        stub(operation.method(), status, problem(status, wireCode));

        assertThatThrownBy(() -> operation.call().accept(adapter))
                .isInstanceOfSatisfying(PricingManagementException.class,
                        e -> assertThat(e.getCode()).isEqualTo(code))
                .hasMessageNotContaining("secret")
                .hasMessageNotContaining(TOKEN)
                .hasMessageNotContaining(COURSE_ID);
    }

    static Stream<Arguments> unexpectedAnswers() {
        return operations().stream().flatMap(operation -> Stream.of(
                Arguments.of(operation, 201, "{}"),
                Arguments.of(operation, 204, ""),
                Arguments.of(operation, 401, problem(401, "UNAUTHENTICATED")),
                Arguments.of(operation, 429, problem(429, "RATE_LIMITED")),
                Arguments.of(operation, 500, problem(500, "INTERNAL")),
                Arguments.of(operation, 503, "<html>down</html>"),
                // a refusal whose code is not one of the expected ones, or that has none, or no readable body
                Arguments.of(operation, 400, problem(400, "SOMETHING_NEW")),
                Arguments.of(operation, 403, "{\"detail\":\"secret detail\"}"),
                Arguments.of(operation, 404, problem(404, "")),
                Arguments.of(operation, 422, "<html>unprocessable</html>"),
                Arguments.of(operation, 422, "")));
    }

    @ParameterizedTest(name = "[{index}] {0} answered {1}")
    @MethodSource("unexpectedAnswers")
    @DisplayName("everything unexpected is unavailable, with nothing of the reply or the token in the failure")
    void unexpectedIsUnavailable(Operation operation, int status, String body) {
        stub(operation.method(), status, body);

        assertThatThrownBy(() -> operation.call().accept(adapter))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageNotContaining("secret")
                .hasMessageNotContaining(TOKEN);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("everyOperation")
    @DisplayName("a success without a usable body is unavailable")
    void unusableSuccessIsUnavailable(Operation operation) {
        for (String body : List.of(
                "{}",
                PRICING_JSON.replace("\"ARS\"", "\"XXXX\""),
                PRICING_JSON.replace("\"version\": 3,", ""),
                PRICING_JSON.replace("\"individualSurchargePercent\": 20.00,", ""),
                "<html>not json</html>",
                "")) {
            stub(operation.method(), 200, body);

            assertThatThrownBy(() -> operation.call().accept(adapter))
                    .as(body).isInstanceOf(ServiceUnavailableException.class);
        }
    }

    @Test
    @DisplayName("a dropped connection and a response slower than the timeout are unavailable")
    void transportErrorsAndTimeout(WireMockRuntimeInfo wireMock) {
        stubFor(request("GET", urlPathEqualTo(PATH))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
        assertThatThrownBy(() -> adapter.findPricing(TOKEN, COURSE_ID))
                .isInstanceOf(ServiceUnavailableException.class).hasMessageNotContaining(TOKEN);

        stubFor(request("PUT", urlPathEqualTo(PATH)).willReturn(aResponse().withStatus(200)
                .withFixedDelay(2_000).withHeader("Content-Type", "application/json").withBody(PRICING_JSON)));
        assertThatThrownBy(() -> adapterWith(wireMock, SHORT_TIMEOUT).updatePricing(TOKEN, COURSE_ID, CHANGE))
                .isInstanceOf(ServiceUnavailableException.class).hasMessageNotContaining(TOKEN);
    }

    // ---- what each call sends and returns ----

    @Test
    @DisplayName("findPricing maps every field of the published price")
    void findPricing() {
        stub("GET", 200, PRICING_JSON);

        assertThat(adapter.findPricing(TOKEN, COURSE_ID)).contains(PRICING);
    }

    @Test
    @DisplayName("a course without a published price is an empty answer, not a failure")
    void noPublishedPrice() {
        stub("GET", 404, problem(404, "PHYSICAL_COURSE_PRICING_NOT_FOUND"));

        assertThat(adapter.findPricing(TOKEN, COURSE_ID)).isEqualTo(Optional.empty());
    }

    @Test
    @DisplayName("updatePricing sends the price, the surcharge, the reason and the fixed currency ARS")
    void updatePricing() {
        stub("PUT", 200, PRICING_JSON);

        ManagedCoursePricing updated = adapter.updatePricing(TOKEN, COURSE_ID, CHANGE);

        assertThat(updated).isEqualTo(PRICING);
        verify(putRequestedFor(urlPathEqualTo(PATH)).withRequestBody(equalToJson(
                "{\"monthlyPrice\": 25000.50, \"currency\": \"ARS\", \"individualSurchargePercent\": 20,"
                        + " \"reason\": \"Ajuste de noviembre\"}", false, false)));
    }

    @Test
    @DisplayName("a PRICING_NOT_FOUND answer to a write is not an expected refusal: unavailable")
    void writeCannotBeMissingPricing() {
        stub("PUT", 404, problem(404, "PHYSICAL_COURSE_PRICING_NOT_FOUND"));

        assertThatThrownBy(() -> adapter.updatePricing(TOKEN, COURSE_ID, CHANGE))
                .isInstanceOf(ServiceUnavailableException.class);
    }
}
