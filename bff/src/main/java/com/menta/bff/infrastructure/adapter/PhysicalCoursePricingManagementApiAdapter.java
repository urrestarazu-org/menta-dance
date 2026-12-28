package com.menta.bff.infrastructure.adapter;

import com.menta.bff.application.dto.CoursePricingChange;
import com.menta.bff.application.dto.ManagedCoursePricing;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient;
import com.menta.bff.infrastructure.config.BillingApiProperties;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * WebClient adapter for the management of the pricing of a physical course (#369): the {@code GET} and {@code PUT}
 * of {@code /api/v1/billing/physical/courses/{courseId}/pricing}, as {@code billing-v1.yaml} describes them.
 *
 * <p>The calls send {@code Authorization: Bearer <token>}. The token only ever travels in that header: it is
 * never put in a log line or an exception message, and neither are identifiers, amounts, reasons or any
 * response. A refusal with one of the expected codes (400, 403, 404 or 422) becomes a
 * {@link PhysicalCoursePricingManagementApiClient.PricingManagementException}; every other outcome (401, 429,
 * 5xx, an unexpected status or code, an unreadable or incomplete body, a transport error, a timeout) becomes a
 * {@link PhysicalCoursePricingManagementApiClient.ServiceUnavailableException}, as the other authenticated
 * adapters do: the API makes the real authorization decision.
 * </p>
 *
 * <p>The only field read from an error body is its {@code code}. A {@code 404 PHYSICAL_COURSE_PRICING_NOT_FOUND}
 * on the read is the normal state of a course whose price was never published: it is an empty answer. The
 * currency of a write is always {@code ARS}: the screen has no selector for it.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer. Uses an explicit constructor because
 * {@code @Qualifier} cannot be carried by Lombok's {@code @RequiredArgsConstructor}.
 * </p>
 */
@Slf4j
@Component
public class PhysicalCoursePricingManagementApiAdapter implements PhysicalCoursePricingManagementApiClient {

    private static final String PRICING_ENDPOINT = "/api/v1/billing/physical/courses/{courseId}/pricing";
    private static final String CURRENCY = "ARS";
    private static final String PRICING_NOT_FOUND = "PHYSICAL_COURSE_PRICING_NOT_FOUND";
    private static final Set<Integer> REFUSAL_STATUSES = Set.of(400, 403, 404, 422);
    private static final Map<String, PricingManagementException.Code> REFUSAL_CODES = Map.of(
            "INVALID_REQUEST", PricingManagementException.Code.INVALID_REQUEST,
            "PRICING_NOT_OWNED", PricingManagementException.Code.COURSE_NOT_OWNED,
            "PHYSICAL_COURSE_NOT_FOUND", PricingManagementException.Code.COURSE_NOT_FOUND,
            "INVALID_INDIVIDUAL_SURCHARGE", PricingManagementException.Code.INVALID_SURCHARGE);

    private final WebClient webClient;
    private final BillingApiProperties properties;

    public PhysicalCoursePricingManagementApiAdapter(
            @Qualifier("billingApiWebClient") WebClient webClient, BillingApiProperties properties) {
        this.webClient = webClient;
        this.properties = properties;
    }

    @Override
    public Optional<ManagedCoursePricing> findPricing(String accessToken, String courseId) {
        return call("get pricing", webClient.get().uri(PRICING_ENDPOINT, courseId), accessToken, true);
    }

    @Override
    public ManagedCoursePricing updatePricing(String accessToken, String courseId, CoursePricingChange change) {
        PricingWriteWire body = new PricingWriteWire(
                change.monthlyPrice(), CURRENCY, change.individualSurchargePercent(), change.reason());
        return call("update pricing", webClient.put().uri(PRICING_ENDPOINT, courseId).bodyValue(body), accessToken,
                false)
                // A write never reads "missing" as empty, so the answer is always present here.
                .orElseThrow();
    }

    /**
     * Sends the request with the bearer token and reads the answer: a 200 is the success, the expected refusals
     * are typed, everything else is unavailable. When {@code missingIsEmpty}, a {@code 404} that says the pricing
     * was never published is an empty result.
     */
    private Optional<ManagedCoursePricing> call(
            String operation, WebClient.RequestHeadersSpec<?> request, String accessToken, boolean missingIsEmpty) {
        try {
            Optional<PricingWire> wire = request
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .exchangeToMono(response -> read(response, missingIsEmpty))
                    .timeout(properties.getTimeout())
                    .block();
            if (wire == null) {
                throw unavailable(operation + " answered without a body");
            }
            return wire.map(PhysicalCoursePricingManagementApiAdapter::toPricing);
        } catch (PricingManagementException | ServiceUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            // Class name only: nothing from the request (headers, body) or the response may reach a log.
            log.warn("Billing API {} call failed: {}", operation, e.getClass().getSimpleName());
            throw new ServiceUnavailableException("Billing API unavailable", e);
        }
    }

    /** Only a 200 is success; a refusal needs its code, any other error body is released unread. */
    private static Mono<Optional<PricingWire>> read(ClientResponse response, boolean missingIsEmpty) {
        int status = response.statusCode().value();
        if (status == 200) {
            return response.bodyToMono(PricingWire.class).map(Optional::of);
        }
        if (REFUSAL_STATUSES.contains(status)) {
            return response.bodyToMono(ProblemWire.class)
                    .flatMap(problem -> missingIsEmpty && status == 404 && PRICING_NOT_FOUND.equals(problem.code())
                            ? Mono.just(Optional.<PricingWire>empty())
                            : Mono.<Optional<PricingWire>>error(refusal(status, problem)))
                    .switchIfEmpty(Mono.error(unavailable("answered " + status + " without a body")));
        }
        return response.releaseBody().then(Mono.error(unavailable("answered " + status)));
    }

    private static RuntimeException refusal(int status, ProblemWire problem) {
        PricingManagementException.Code code = REFUSAL_CODES.get(problem.code());
        return code == null ? unavailable("answered " + status) : new PricingManagementException(code);
    }

    private static ManagedCoursePricing toPricing(PricingWire wire) {
        if (wire.courseId() == null || wire.monthlyPrice() == null || wire.currency() == null
                || wire.individualSurchargePercent() == null || wire.version() == null
                || wire.updatedAt() == null) {
            throw unavailable("pricing is incomplete");
        }
        // An unknown currency code throws a RuntimeException, which becomes unavailable.
        Currency.getInstance(wire.currency());
        return new ManagedCoursePricing(wire.courseId(), wire.monthlyPrice(), wire.currency(),
                wire.individualSurchargePercent(), wire.version(), wire.updatedAt());
    }

    private static ServiceUnavailableException unavailable(String reason) {
        return new ServiceUnavailableException("Billing API unavailable: " + reason);
    }

    /** {@code PhysicalCoursePricingResponse}. */
    private record PricingWire(
            String courseId, BigDecimal monthlyPrice, String currency, BigDecimal individualSurchargePercent,
            Integer version, Instant updatedAt) {
    }

    /** {@code UpdatePhysicalCoursePricingRequest}. */
    private record PricingWriteWire(
            BigDecimal monthlyPrice, String currency, BigDecimal individualSurchargePercent, String reason) {
    }

    /** The only field read from an error body. */
    private record ProblemWire(String code) {
    }
}
