package com.menta.bff.application.usecase;

/**
 * Use case that reads the pricing screen of a physical course (#369): the course and its published pricing, if any.
 *
 * <p>Part of Clean Architecture application layer. The course is looked for among the ones the Physical API
 * lists for the caller, which means an instructor never reads the pricing screen of a course that is not theirs.
 * </p>
 */
public interface GetCoursePricingViewUseCase {

    /**
     * Reads the course and its pricing.
     *
     * @param accessToken caller's access token
     * @param courseId    identifier of the course as it came in the URL
     * @return the view; with no pricing fields when none was published
     * @throws com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.PricingManagementException
     *         with {@code COURSE_NOT_FOUND} when the id is not a UUID, without calling any API, or when the
     *         caller's courses do not include it; with {@code COURSE_NOT_OWNED} when the API says so
     * @throws com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.ServiceUnavailableException
     *         when either API fails
     */
    CoursePricingView execute(String accessToken, String courseId);
}
