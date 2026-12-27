package com.menta.bff.application.usecase;

/**
 * Use case that reads one purchase stranded in {@code EXCEPTION} with everything the administrator needs to close
 * it (#924).
 *
 * <p>Part of Clean Architecture application layer. Failures of the API reach the caller as
 * {@code AdminBillingApiClient.PaymentRefusalException} or
 * {@code AdminBillingApiClient.ServiceUnavailableException}, so the screen words each one.
 * </p>
 */
public interface GetExceptionPurchaseUseCase {

    /**
     * Reads the purchase.
     *
     * @param accessToken caller's access token
     * @param purchaseId  identifier of the purchase as it came in the URL
     * @return the purchase, already worded for the screen
     * @throws com.menta.bff.application.port.out.AdminBillingApiClient.PaymentRefusalException with
     *         {@code PURCHASE_NOT_FOUND} when the id is not a UUID (without calling the API), or any refusal of
     *         the API, such as the purchase no longer being in exception
     */
    ExceptionPurchaseDetailView execute(String accessToken, String purchaseId);
}
