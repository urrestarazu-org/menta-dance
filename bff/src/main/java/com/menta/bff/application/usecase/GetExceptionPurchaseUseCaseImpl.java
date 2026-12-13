package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.ExceptionPurchaseDetail;
import com.menta.bff.application.port.out.AdminBillingApiClient;
import com.menta.bff.application.port.out.AdminBillingApiClient.PaymentRefusalException.Code;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;

/** Implementation of {@link GetExceptionPurchaseUseCase}: it validates the id and words the purchase. */
@RequiredArgsConstructor
public class GetExceptionPurchaseUseCaseImpl implements GetExceptionPurchaseUseCase {

    private final AdminBillingApiClient adminBillingApiClient;
    private final ZoneId displayZone;

    @Override
    public ExceptionPurchaseDetailView execute(String accessToken, String purchaseId) {
        String token = ManualPaymentSupport.token(accessToken);
        String id = ManualPaymentSupport.uuid(purchaseId, Code.PURCHASE_NOT_FOUND);
        ExceptionPurchaseDetail detail = adminBillingApiClient.getPurchaseInException(token, id);
        return new PaymentViewFactory(displayZone).of(detail);
    }
}
