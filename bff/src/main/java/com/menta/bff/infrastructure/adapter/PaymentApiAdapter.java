package com.menta.bff.infrastructure.adapter;

import com.menta.bff.application.dto.OwnPayment;
import com.menta.bff.application.dto.PaymentProofFile;
import com.menta.bff.application.port.out.BillingApiClient;
import com.menta.bff.application.port.out.PaymentApiClient;
import com.menta.bff.infrastructure.config.BillingApiProperties;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * WebClient adapter for the student's own payments in the Billing API: the list (#363), the status
 * of one payment and the proof of a bank transfer, shared by the class purchase (#553) and the
 * subscription (#362).
 *
 * <p>The token only ever travels in the {@code Authorization} header: it is never put in a log line
 * or an exception message, and neither are request or response bodies nor the proof file, which is
 * forwarded from memory and never written anywhere. Only the documented answers become typed failures
 * (a 404, a rejected proof, a spent upload budget); every other outcome (any other status, an
 * unreadable or incomplete body, a timeout, a transport error) becomes a
 * {@link BillingApiClient.ServiceUnavailableException}, so callers fail closed. A value of an
 * enum-like field this BFF does not know maps to {@code UNKNOWN} instead.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Slf4j
@Component
public class PaymentApiAdapter implements PaymentApiClient {

    private static final String PAYMENTS_ME = "/api/v1/billing/payments/me";
    private static final String PAYMENT = "/api/v1/billing/payments/{paymentId}";
    private static final String PROOF = "/api/v1/billing/payments/{paymentId}/proof";

    private final WebClient webClient;
    private final BillingApiProperties properties;

    public PaymentApiAdapter(
            @Qualifier("billingApiWebClient") WebClient webClient, BillingApiProperties properties) {
        this.webClient = webClient;
        this.properties = properties;
    }

    @Override
    public List<OwnPayment> listOwnPayments(String accessToken, int limit) {
        try {
            PaymentWire[] wire = webClient.get()
                    .uri(uri -> uri.path(PAYMENTS_ME).queryParam("limit", limit).build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .exchangeToMono(PaymentApiAdapter::readPayments)
                    .timeout(properties.getTimeout())
                    .block();
            if (wire == null) {
                throw unavailable("payments response has no body");
            }
            return Arrays.stream(wire).map(PaymentApiAdapter::toDomain).toList();
        } catch (BillingApiClient.ServiceUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            // Class name only: nothing from the request (headers, body) may reach a log.
            log.error("Billing API payments call failed: {}", e.getClass().getSimpleName());
            throw new BillingApiClient.ServiceUnavailableException("Billing API unavailable", e);
        }
    }

    @Override
    public OwnPayment.Status getPaymentStatus(String accessToken, String paymentId) {
        StatusWire wire = call("payment status", webClient.get().uri(PAYMENT, paymentId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .exchangeToMono(response -> response.statusCode().is2xxSuccessful()
                        ? response.bodyToMono(StatusWire.class)
                        : failure(response, false)));
        if (wire == null || wire.status() == null) {
            throw unavailable("payment status response is incomplete");
        }
        return ApiEnums.parse(OwnPayment.Status.class, wire.status());
    }

    @Override
    public void submitPaymentProof(String accessToken, String paymentId, PaymentProofFile proof) {
        MultipartBodyBuilder parts = new MultipartBodyBuilder();
        parts.part("file", new ByteArrayResource(proof.content()))
                .filename(proof.fileName())
                .contentType(MediaType.parseMediaType(proof.contentType()));
        call("payment proof", webClient.post().uri(PROOF, paymentId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .body(BodyInserters.fromMultipartData(parts.build()))
                .exchangeToMono(response -> response.statusCode().is2xxSuccessful()
                        ? response.releaseBody().then(Mono.<Void>empty())
                        : failure(response, true)));
    }

    /** Blocks on one call; a failure that is not typed by this port becomes unavailable, logged by class only. */
    private <T> T call(String operation, Mono<T> exchange) {
        try {
            return exchange.timeout(properties.getTimeout()).block();
        } catch (PaymentFailureException | BillingApiClient.NotFoundException
                 | BillingApiClient.ServiceUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            // Class name only: nothing from the request (headers, body, file) may reach a log.
            log.error("Billing API {} call failed: {}", operation, e.getClass().getSimpleName());
            throw new BillingApiClient.ServiceUnavailableException("Billing API unavailable", e);
        }
    }

    /**
     * The documented failures of one payment: 404 for both calls, 400 and 429 only for a proof upload.
     * The body is released unread, so no upstream detail travels.
     */
    private static <T> Mono<T> failure(ClientResponse response, boolean proofUpload) {
        int status = response.statusCode().value();
        RuntimeException failure;
        if (status == 404) {
            failure = new BillingApiClient.NotFoundException("Payment not found");
        } else if (proofUpload && status == 400) {
            failure = new ProofRejectedException("Billing API rejected the proof");
        } else if (proofUpload && status == 429) {
            failure = new TooManyProofsException("Proof upload budget spent");
        } else {
            failure = unavailable("answered " + status);
        }
        return response.releaseBody().then(Mono.error(failure));
    }

    private static Mono<PaymentWire[]> readPayments(ClientResponse response) {
        if (response.statusCode().is2xxSuccessful()) {
            return response.bodyToMono(PaymentWire[].class);
        }
        return response.releaseBody()
                .then(Mono.error(unavailable("answered " + response.statusCode().value())));
    }

    private static OwnPayment toDomain(PaymentWire wire) {
        PaymentWire payment = required(wire);
        ItemWire item = required(payment.item());
        return new OwnPayment(
                ApiEnums.parse(OwnPayment.Status.class, required(payment.status())),
                required(payment.amount()), required(payment.currency()),
                ApiEnums.parse(OwnPayment.Method.class, required(payment.paymentMethod())),
                required(payment.createdAt()),
                ApiEnums.parse(OwnPayment.ItemType.class, required(item.type())), item.name());
    }

    private static <T> T required(T value) {
        if (value == null) {
            throw unavailable("payments response is incomplete");
        }
        return value;
    }

    private static BillingApiClient.ServiceUnavailableException unavailable(String reason) {
        return new BillingApiClient.ServiceUnavailableException("Billing API unavailable: " + reason);
    }

    /**
     * The fields of an own payment the history page shows; the rest ({@code paymentId}, anything
     * added later) is ignored. Only {@code item.name} may be absent: it is {@code null} for a
     * physical course.
     */
    private record PaymentWire(
            String status, BigDecimal amount, String currency, String paymentMethod, Instant createdAt,
            ItemWire item) {
    }

    private record ItemWire(String type, String name) {
    }

    /** The only field of a payment status the BFF reads; dates and fulfillment are ignored. */
    private record StatusWire(String status) {
    }
}
