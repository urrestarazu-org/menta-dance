package com.menta.bff.infrastructure.adapter;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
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
import com.menta.bff.application.dto.OwnPayment.Status;
import com.menta.bff.application.dto.PaymentProofFile;
import com.menta.bff.application.port.out.BillingApiClient;
import com.menta.bff.application.port.out.PaymentApiClient;
import com.menta.bff.infrastructure.config.BillingApiProperties;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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
 * The proof upload and the status read of one payment through {@link PaymentApiAdapter}: the
 * shared bank transfer steps of the physical purchase (#553) and the subscription (#362).
 */
@WireMockTest
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("PaymentApiAdapter proof upload and payment status")
class PaymentApiAdapterProofAndStatusTest {

    private static final String PAYMENT_ID = "00000000-0000-0000-0000-0000000000a1";
    private static final String PAYMENT = "/api/v1/billing/payments/" + PAYMENT_ID;
    private static final String PROOF = PAYMENT + "/proof";
    private static final String TOKEN = "access-token-abc";
    private static final String BEARER = "Bearer " + TOKEN;
    private static final String FILE_MARKER = "CONTENIDO-SECRETO-DEL-COMPROBANTE";

    private PaymentApiAdapter adapter;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wireMock) {
        adapter = adapterWith(wireMock, Duration.ofSeconds(1));
    }

    private static PaymentApiAdapter adapterWith(WireMockRuntimeInfo wireMock, Duration timeout) {
        BillingApiProperties properties = new BillingApiProperties();
        properties.setBaseUrl(wireMock.getHttpBaseUrl());
        properties.setTimeout(timeout);
        return new PaymentApiAdapter(WebClient.builder().baseUrl(wireMock.getHttpBaseUrl()).build(), properties);
    }

    private static void stubProblem(com.github.tomakehurst.wiremock.client.MappingBuilder mapping, int status,
            String code) {
        stubFor(mapping.willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"status\":" + status + ",\"code\":\"" + code + "\"}")));
    }

    private static void stubStatus(String body) {
        stubFor(get(urlEqualTo(PAYMENT)).willReturn(aResponse().withStatus(200)
                .withHeader("Content-Type", "application/json").withBody(body)));
    }

    private static PaymentProofFile proof() {
        return new PaymentProofFile("recibo.png", "image/png", FILE_MARKER.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("a proof is sent as multipart field file with the bearer token")
    void proofUpload() {
        stubFor(post(urlEqualTo(PROOF)).willReturn(aResponse().withStatus(200)));

        adapter.submitPaymentProof(TOKEN, PAYMENT_ID, proof());

        verify(postRequestedFor(urlEqualTo(PROOF)).withHeader("Authorization", equalTo(BEARER))
                .withHeader("Content-Type", containing("multipart/form-data"))
                .withRequestBody(containing("name=\"file\""))
                .withRequestBody(containing("filename=\"recibo.png\""))
                .withRequestBody(containing("image/png")));
    }

    @ParameterizedTest(name = "proof {0} {1} -> {2}")
    @CsvSource({
        "400, PAYMENT_PROOF_REJECTED, ProofRejectedException",
        "404, PAYMENT_NOT_FOUND, NotFoundException",
        "429, BANK_TRANSFER_RATE_LIMITED, TooManyProofsException",
        "409, PAYMENT_STATE_CONFLICT, ServiceUnavailableException",
        "503, BILLING_DEGRADED, ServiceUnavailableException",
        "401, UNAUTHORIZED, ServiceUnavailableException"})
    void proofErrors(int status, String code, String expected) {
        stubProblem(post(urlEqualTo(PROOF)), status, code);

        assertThatThrownBy(() -> adapter.submitPaymentProof(TOKEN, PAYMENT_ID, proof()))
                .satisfies(e -> assertThat(e.getClass().getSimpleName()).isEqualTo(expected))
                .hasMessageNotContaining(TOKEN)
                .hasMessageNotContaining(code);
    }

    @Test
    @DisplayName("the rejected proof and the spent budget are typed failures of the shared payments port")
    void proofFailuresAreTyped() {
        stubProblem(post(urlEqualTo(PROOF)), 400, "PAYMENT_PROOF_REJECTED");
        assertThatThrownBy(() -> adapter.submitPaymentProof(TOKEN, PAYMENT_ID, proof()))
                .isInstanceOf(PaymentApiClient.ProofRejectedException.class)
                .isInstanceOf(PaymentApiClient.PaymentFailureException.class);

        stubProblem(post(urlEqualTo(PROOF)), 429, "BANK_TRANSFER_RATE_LIMITED");
        assertThatThrownBy(() -> adapter.submitPaymentProof(TOKEN, PAYMENT_ID, proof()))
                .isInstanceOf(PaymentApiClient.TooManyProofsException.class);
    }

    @Test
    @DisplayName("a dropped connection or a timeout on the upload is unavailable")
    void proofTransportErrors(WireMockRuntimeInfo wireMock) {
        stubFor(post(urlEqualTo(PROOF)).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
        assertThatThrownBy(() -> adapter.submitPaymentProof(TOKEN, PAYMENT_ID, proof()))
                .isInstanceOf(BillingApiClient.ServiceUnavailableException.class);

        stubFor(post(urlEqualTo(PROOF)).willReturn(aResponse().withStatus(200).withFixedDelay(1000)));
        assertThatThrownBy(() -> adapterWith(wireMock, Duration.ofMillis(100))
                .submitPaymentProof(TOKEN, PAYMENT_ID, proof()))
                .isInstanceOf(BillingApiClient.ServiceUnavailableException.class);
    }

    @ParameterizedTest(name = "payment status {0} maps to itself")
    @ValueSource(strings = {"AWAITING_PROVIDER", "AWAITING_MANUAL_VERIFICATION", "RECONCILIATION_REQUIRED",
        "COMPLETED", "REJECTED", "CANCELLED", "EXPIRED"})
    void paymentStatus(String status) {
        stubStatus("{\"status\":\"" + status + "\",\"createdAt\":\"2026-10-10T12:00:00Z\","
                + "\"updatedAt\":\"2026-10-10T12:01:00Z\",\"fulfillment\":null}");

        assertThat(adapter.getPaymentStatus(TOKEN, PAYMENT_ID)).isEqualTo(Status.valueOf(status));
        verify(getRequestedFor(urlEqualTo(PAYMENT)).withHeader("Authorization", equalTo(BEARER)));
    }

    @Test
    @DisplayName("a payment status this BFF does not know reads as UNKNOWN, never as a success")
    void unknownPaymentStatus() {
        stubStatus("{\"status\":\"REFUNDED\"}");

        assertThat(adapter.getPaymentStatus(TOKEN, PAYMENT_ID)).isEqualTo(Status.UNKNOWN);
    }

    @Test
    @DisplayName("a payment that is not the caller's (404) is not found")
    void paymentNotFound() {
        stubProblem(get(urlEqualTo(PAYMENT)), 404, "PAYMENT_NOT_FOUND");

        assertThatThrownBy(() -> adapter.getPaymentStatus(TOKEN, PAYMENT_ID))
                .isInstanceOf(BillingApiClient.NotFoundException.class)
                .hasMessageNotContaining("PAYMENT_NOT_FOUND");
    }

    @ParameterizedTest(name = "a {0} status answer fails closed")
    @ValueSource(ints = {400, 401, 403, 429, 500, 503})
    void paymentStatusFailsClosed(int status) {
        stubProblem(get(urlEqualTo(PAYMENT)), status, "SECRET_DETAIL");

        assertThatThrownBy(() -> adapter.getPaymentStatus(TOKEN, PAYMENT_ID))
                .isInstanceOf(BillingApiClient.ServiceUnavailableException.class)
                .hasMessageNotContaining("SECRET_DETAIL")
                .hasMessageNotContaining(TOKEN);
    }

    @ParameterizedTest(name = "an unusable status body fails closed: {0}")
    @ValueSource(strings = {"not json", "", "{}", "{\"status\":null}"})
    void unusableStatusBody(String body) {
        stubStatus(body);

        assertThatThrownBy(() -> adapter.getPaymentStatus(TOKEN, PAYMENT_ID))
                .isInstanceOf(BillingApiClient.ServiceUnavailableException.class);
    }

    @Test
    @DisplayName("neither the token nor the file content reaches the logs, even when the calls fail")
    void nothingSensitiveIsLogged(CapturedOutput output) {
        stubFor(post(urlEqualTo(PROOF)).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
        assertThatThrownBy(() -> adapter.submitPaymentProof(TOKEN, PAYMENT_ID, proof()))
                .isInstanceOf(RuntimeException.class);
        stubFor(get(urlEqualTo(PAYMENT)).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
        assertThatThrownBy(() -> adapter.getPaymentStatus(TOKEN, PAYMENT_ID)).isInstanceOf(RuntimeException.class);

        assertThat(output.getAll()).contains("Billing API")
                .doesNotContain(TOKEN).doesNotContain("Authorization").doesNotContain(FILE_MARKER);
    }
}
