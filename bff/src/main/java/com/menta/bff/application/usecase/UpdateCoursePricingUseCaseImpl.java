package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.CoursePricingChange;
import com.menta.bff.application.dto.ManagedCoursePricing;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.PricingManagementException;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.PricingManagementException.Code;
import lombok.RequiredArgsConstructor;

/** Implementation of {@link UpdateCoursePricingUseCase}: checks what can never be sent, the API decides the rest. */
@RequiredArgsConstructor
public class UpdateCoursePricingUseCaseImpl implements UpdateCoursePricingUseCase {

    private final PhysicalCoursePricingManagementApiClient pricingApiClient;

    @Override
    public ManagedCoursePricing execute(String accessToken, String courseId, CoursePricingChange change) {
        String token = CoursePricingSupport.token(accessToken);
        String id = CoursePricingSupport.courseId(courseId);
        if (change == null || change.monthlyPrice() == null || change.monthlyPrice().signum() < 0
                || change.individualSurchargePercent() == null) {
            throw new PricingManagementException(Code.INVALID_REQUEST);
        }
        CoursePricingChange checked = new CoursePricingChange(
                change.monthlyPrice(), change.individualSurchargePercent(),
                CoursePricingSupport.reason(change.reason()));
        return pricingApiClient.updatePricing(token, id, checked);
    }
}
