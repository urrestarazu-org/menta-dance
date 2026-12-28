package com.menta.bff.application.port.out;

import com.menta.bff.application.dto.CoursePricingChange;
import com.menta.bff.application.dto.ManagedCoursePricing;
import java.util.Optional;

/**
 * Port for the management of the pricing of a physical course (#369): the calls of the Billing API under
 * {@code /api/v1/billing/physical/courses/{courseId}/pricing}. The public class page keeps reading the price
 * through {@link BillingApiClient}; this port is the staff's, complete and authenticated.
 *
 * <p>The calls are authenticated with the staff member's access token, which only ever travels in the
 * {@code Authorization} header: it is never logged nor put in an exception message. Neither are identifiers,
 * amounts, reasons or any response or error body.
 * </p>
 *
 * <p>Every method throws {@link PricingManagementException} when the API refuses the request with one of the
 * expected codes, and {@link ServiceUnavailableException} for every other failure: timeout, transport error,
 * 401, 429, 5xx, an unexpected status or code, or an unusable body.
 * </p>
 */
public interface PhysicalCoursePricingManagementApiClient {

    /**
     * Reads the pricing published for a course ({@code GET}, public in the API).
     *
     * @param accessToken caller's access token
     * @param courseId    identifier of the course, already validated as a UUID by the caller
     * @return the pricing, or empty when none has been published yet
     */
    Optional<ManagedCoursePricing> findPricing(String accessToken, String courseId);

    /**
     * Publishes a new version of the pricing, or the first one ({@code PUT}, 200). The currency is always
     * {@code ARS}.
     *
     * @param accessToken caller's access token
     * @param courseId    identifier of the course, already validated as a UUID by the caller
     * @param change      the new price, surcharge and reason
     * @return the pricing as published
     */
    ManagedCoursePricing updatePricing(String accessToken, String courseId, CoursePricingChange change);

    /**
     * The API refused the request with a code the screens word. Anything else is a
     * {@link ServiceUnavailableException}. Its message is for logs only.
     */
    class PricingManagementException extends RuntimeException {

        /** What the API refused, by the codes of {@code Problem.code} it answers on these endpoints. */
        public enum Code {
            /** 400 {@code INVALID_REQUEST}: invalid body, or a blank reason. */
            INVALID_REQUEST,
            /** 403 {@code PRICING_NOT_OWNED}: an instructor does not own the course. */
            COURSE_NOT_OWNED,
            /** 404 {@code PHYSICAL_COURSE_NOT_FOUND}: the course does not exist. */
            COURSE_NOT_FOUND,
            /** 422 {@code INVALID_INDIVIDUAL_SURCHARGE}: the surcharge is not more than zero. */
            INVALID_SURCHARGE
        }

        private final Code code;

        public PricingManagementException(Code code) {
            super("Billing API refused the request: " + code);
            this.code = code;
        }

        public Code getCode() {
            return code;
        }
    }

    /** The pricing could not be obtained or changed. Its message is for logs only. */
    class ServiceUnavailableException extends RuntimeException {
        public ServiceUnavailableException(String message) {
            super(message);
        }

        public ServiceUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
