package com.menta.bff.application.usecase;

import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.PricingManagementException;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.PricingManagementException.Code;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.ServiceUnavailableException;

/** What the course pricing use cases share: the checks of what can never be sent to the API. */
final class CoursePricingSupport {

    /** The BFF's own limit for a reason; the API sets none. */
    static final int MAX_REASON_LENGTH = 500;

    private CoursePricingSupport() {
    }

    /** A call without an access token cannot succeed: it reads as unavailable, without calling the API. */
    static String token(String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            throw new ServiceUnavailableException("No access token for the Billing API");
        }
        return accessToken;
    }

    /** Only a canonical UUID reaches a path; anything else cannot be a course. */
    static String courseId(String courseId) {
        String id = UuidFormat.normalize(courseId);
        if (id == null) {
            throw new PricingManagementException(Code.COURSE_NOT_FOUND);
        }
        return id;
    }

    /** A reason is required: trimmed, it must not be blank nor exceed {@link #MAX_REASON_LENGTH}. */
    static String reason(String reason) {
        String trimmed = reason == null ? "" : reason.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_REASON_LENGTH) {
            throw new PricingManagementException(Code.INVALID_REQUEST);
        }
        return trimmed;
    }
}
