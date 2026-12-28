package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.CoursePricingChange;
import com.menta.bff.application.dto.ManagedCoursePricing;

/**
 * Use case that publishes the pricing of a physical course from the management form (#369): the first one, or a
 * new version of the existing one. The currency is always {@code ARS}.
 *
 * <p>Part of Clean Architecture application layer. Ownership and the rule that the individual surcharge is more
 * than zero are the API's: its refusals reach the caller as {@code PricingManagementException}.
 * </p>
 */
public interface UpdateCoursePricingUseCase {

    /**
     * Publishes the pricing.
     *
     * @param accessToken caller's access token
     * @param courseId    identifier of the course; one that is not a UUID is a course that does not exist
     * @param change      the new price, surcharge and reason; the reason is required and at most 500 characters
     * @return the pricing as published
     */
    ManagedCoursePricing execute(String accessToken, String courseId, CoursePricingChange change);
}
