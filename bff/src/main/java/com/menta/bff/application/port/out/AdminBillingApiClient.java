package com.menta.bff.application.port.out;

import com.menta.bff.application.dto.CorrectionDecision;
import com.menta.bff.application.dto.ExceptionPurchaseDetail;
import com.menta.bff.application.dto.ExceptionPurchasePage;
import com.menta.bff.application.dto.PaymentDetail;
import com.menta.bff.application.dto.PaymentProof;
import com.menta.bff.application.dto.PendingPaymentPage;
import com.menta.bff.application.dto.PurchaseResolution;
import com.menta.bff.application.dto.UserSubscription;
import java.time.Instant;
import java.util.List;

/**
 * Port for the administrator's manual payment verification (#370): the calls of the Billing API under
 * {@code /api/v1/admin/billing/payments}, and for the subscriptions of an account (#371), under
 * {@code /api/v1/admin/billing/subscriptions}. It is a different port from {@link BillingApiClient}, which is public
 * and carries no token on purpose.
 *
 * <p>The calls are authenticated with the administrator's access token, which only ever travels in the
 * {@code Authorization} header: it is never logged nor put in an exception message. Neither are identifiers,
 * reasons, evidence or any response or error body. The API decides which state transitions are legal
 * (ADR-0038): approving, rejecting and correcting are not idempotent, so repeating one answers
 * {@code ILLEGAL_PAYMENT_STATE_TRANSITION}.
 * </p>
 *
 * <p>Every payment and purchase method throws {@link PaymentRefusalException} when the API refuses the request
 * with one of the expected codes; every subscription method throws {@link SubscriptionRefusalException} instead.
 * All of them throw {@link ServiceUnavailableException} for every other failure: timeout, transport error, 401,
 * 403, 429, 5xx, an unexpected status or code, or an unusable body.
 * </p>
 */
public interface AdminBillingApiClient {

    /**
     * Lists the payments awaiting manual verification, oldest first
     * ({@code GET /payments?status=PENDING&substatus=AWAITING_MANUAL_VERIFICATION}).
     *
     * @param accessToken caller's access token
     * @param page        zero-based page index
     * @param size        page size, at most 50: the API rejects a larger one instead of cutting it
     * @return the requested page; past the last page it has no items but carries the totals
     */
    PendingPaymentPage listPendingPayments(String accessToken, int page, int size);

    /**
     * Reads one payment ({@code GET /payments/{paymentId}}).
     *
     * @param accessToken caller's access token
     * @param paymentId   identifier of the payment, already validated as a UUID by the caller
     * @return the payment; whether it has a proof, never the proof's signed URL
     */
    PaymentDetail getPaymentDetail(String accessToken, String paymentId);

    /**
     * Fetches the transfer proof of a payment: asks the detail for its signed link and follows it, inside the
     * adapter, so neither the link nor its token ever leave it. The proof endpoint is not an admin one: the
     * signed token is its credential, so that second call carries no bearer token.
     *
     * @param accessToken caller's access token
     * @param paymentId   identifier of the payment, already validated as a UUID by the caller
     * @return the proof's bytes and its declared type, one of {@code image/png}, {@code image/jpeg} or
     *         {@code application/pdf}
     * @throws PaymentRefusalException with {@code PAYMENT_NOT_FOUND} when the payment does not exist, or
     *         {@code PROOF_NOT_FOUND} when it has no proof
     * @throws ServiceUnavailableException also when the link is not the expected relative one (the BFF never
     *         follows an arbitrary URL), the proof call fails, or its type is not allowed
     */
    PaymentProof fetchPaymentProof(String accessToken, String paymentId);

    /**
     * Approves a payment awaiting manual verification ({@code POST /payments/{paymentId}/approve}, 200 without
     * body).
     *
     * @param accessToken caller's access token
     * @param paymentId   identifier of the payment, already validated as a UUID by the caller
     */
    void approvePayment(String accessToken, String paymentId);

    /**
     * Rejects a payment awaiting manual verification ({@code POST /payments/{paymentId}/reject}, 200 without
     * body). The API mails the reason to the buyer.
     *
     * @param accessToken caller's access token
     * @param paymentId   identifier of the payment, already validated as a UUID by the caller
     * @param reason      why it is rejected, already trimmed and not blank
     */
    void rejectPayment(String accessToken, String paymentId, String reason);

    /**
     * Imposes an outcome on a payment that needs reconciliation ({@code POST /payments/{paymentId}/corrections},
     * 200 without body). It only applies to a payment in {@code RECONCILIATION_REQUIRED}.
     *
     * @param accessToken caller's access token
     * @param paymentId   identifier of the payment, already validated as a UUID by the caller
     * @param decision    the outcome to impose
     * @param reason      why the correction is made, already trimmed and not blank
     * @param evidence    verifiable evidence for it, already trimmed and not blank
     */
    void correctPayment(String accessToken, String paymentId, CorrectionDecision decision, String reason,
            String evidence);

    /**
     * Lists the purchases stranded in {@code EXCEPTION}, oldest first
     * ({@code GET /purchases?status=EXCEPTION}).
     *
     * @param accessToken caller's access token
     * @param page        zero-based page index
     * @param size        page size, at most 50: the API rejects a larger one instead of cutting it
     * @return the requested page; past the last page it has no items but carries the totals
     */
    ExceptionPurchasePage listPurchasesInException(String accessToken, int page, int size);

    /**
     * Reads one purchase in {@code EXCEPTION} with everything needed to decide ({@code GET /purchases/{purchaseId}},
     * #924).
     *
     * @param accessToken caller's access token
     * @param purchaseId  identifier of the purchase, already validated as a UUID by the caller
     * @return the purchase; whatever the API could not resolve is {@code null}
     * @throws PaymentRefusalException with {@code PURCHASE_NOT_FOUND} when it does not exist or is no longer in
     *         exception, or {@code INVALID_REQUEST}
     */
    ExceptionPurchaseDetail getPurchaseInException(String accessToken, String purchaseId);

    /**
     * Closes a purchase in {@code EXCEPTION} ({@code POST /purchases/{purchaseId}/resolution}, 200 whose body
     * is not needed). Repeating the same decision with the same note is idempotent; any other one on a resolved
     * purchase is {@code PURCHASE_ALREADY_RESOLVED}.
     *
     * @param accessToken caller's access token
     * @param purchaseId  identifier of the purchase, already validated as a UUID by the caller
     * @param resolution  how it is closed
     * @param note        why, already trimmed and not blank
     */
    void resolvePurchase(String accessToken, String purchaseId, PurchaseResolution resolution, String note);

    /**
     * Lists every subscription of an account, newest first ({@code GET /subscriptions?userId=}, #371). The API does
     * not check that the account exists: an unknown one reads as an empty list.
     *
     * @param accessToken caller's access token
     * @param userId      identifier of the account, already validated as a UUID by the caller
     * @return the subscriptions, empty when there are none
     */
    List<UserSubscription> listUserSubscriptions(String accessToken, String userId);

    /**
     * Grants a trial subscription ({@code POST /subscriptions/trial}, 201, #371).
     *
     * @param accessToken caller's access token
     * @param userId      identifier of the account, already validated as a UUID by the caller
     * @param planId      identifier of the plan, already validated as a UUID by the caller
     * @param days        duration, already checked to be between 1 and the maximum by the caller
     * @param reason      why it is granted, already trimmed and not blank; never logged
     * @return the instant on which the trial ends
     * @throws SubscriptionRefusalException with {@code USER_NOT_FOUND}, {@code PLAN_NOT_AVAILABLE},
     *         {@code TRIAL_DURATION_EXCEEDED}, {@code SUBSCRIPTION_ALREADY_ACTIVE}, {@code SUBSCRIPTION_CONFLICT}
     *         or {@code INVALID_REQUEST}
     */
    Instant assignTrialSubscription(String accessToken, String userId, String planId, int days, String reason);

    /**
     * Cancels an active subscription ({@code DELETE /subscriptions/{subscriptionId}}, #371). The access is kept
     * until the end date the subscription already had.
     *
     * @param accessToken    caller's access token
     * @param subscriptionId identifier of the subscription, already validated as a UUID by the caller
     * @param reason         why it is cancelled, already trimmed and not blank; never logged
     * @return the instant until which the access lasts
     * @throws SubscriptionRefusalException with {@code SUBSCRIPTION_NOT_FOUND} (it does not exist or is not
     *         active), {@code SUBSCRIPTION_CONFLICT} or {@code INVALID_REQUEST}
     */
    Instant cancelSubscription(String accessToken, String subscriptionId, String reason);

    /**
     * The API refused a subscription request (#371) with a code the screens word: {@code INVALID_REQUEST} (400),
     * {@code USER_NOT_FOUND} or {@code SUBSCRIPTION_NOT_FOUND} (404), {@code SUBSCRIPTION_ALREADY_ACTIVE} or
     * {@code SUBSCRIPTION_CONFLICT} (409), {@code PLAN_NOT_AVAILABLE} or {@code TRIAL_DURATION_EXCEEDED} (422).
     * Anything else is a {@link ServiceUnavailableException}. Its message is for logs only.
     */
    class SubscriptionRefusalException extends RuntimeException {

        /** The codes of {@code Problem.code} the API answers on the subscription endpoints. */
        public enum Code {
            /** 400: an id that is not a UUID, a blank reason, a non-positive duration or an unreadable body. */
            INVALID_REQUEST,
            /** 404: the account does not exist (trial grant). */
            USER_NOT_FOUND,
            /** 422: the plan does not exist or is not active (trial grant). */
            PLAN_NOT_AVAILABLE,
            /** 422: the trial is longer than the API's maximum (trial grant). */
            TRIAL_DURATION_EXCEEDED,
            /** 409: the account already has a pending or active subscription (trial grant). */
            SUBSCRIPTION_ALREADY_ACTIVE,
            /** 404: the subscription does not exist or is not active (cancellation). */
            SUBSCRIPTION_NOT_FOUND,
            /** 409: another operation changed the subscription at the same time. */
            SUBSCRIPTION_CONFLICT
        }

        private final Code code;

        public SubscriptionRefusalException(Code code) {
            super("Billing API refused the subscription request: " + code);
            this.code = code;
        }

        public Code getCode() {
            return code;
        }
    }

    /**
     * The API refused the request with a code the screens word: {@code INVALID_REQUEST} (400),
     * {@code PAYMENT_NOT_FOUND} or {@code PURCHASE_NOT_FOUND} (404), or a 409 for a state that does not admit the
     * operation. Anything else is a {@link ServiceUnavailableException}. Its message is for logs only.
     */
    class PaymentRefusalException extends RuntimeException {

        /** The codes of {@code Problem.code} the API answers on these endpoints. */
        public enum Code {
            /** 400: an id that is not a UUID, a blank reason or evidence, or an unreadable body. */
            INVALID_REQUEST,
            /** 404: the payment does not exist. */
            PAYMENT_NOT_FOUND,
            /** The payment exists but has no transfer proof. */
            PROOF_NOT_FOUND,
            /** 409: the payment is not in a state that admits the operation, for instance it was already resolved. */
            ILLEGAL_PAYMENT_STATE_TRANSITION,
            /** 404: the purchase does not exist. */
            PURCHASE_NOT_FOUND,
            /** 409: the purchase is not in {@code EXCEPTION} any more. */
            ILLEGAL_PURCHASE_STATE_TRANSITION,
            /** 409: the purchase was already resolved with another decision or note. */
            PURCHASE_ALREADY_RESOLVED
        }

        private final Code code;

        public PaymentRefusalException(Code code) {
            super("Billing API refused the request: " + code);
            this.code = code;
        }

        public Code getCode() {
            return code;
        }
    }

    /** The payments could not be obtained or changed. Its message is for logs only. */
    class ServiceUnavailableException extends RuntimeException {
        public ServiceUnavailableException(String message) {
            super(message);
        }

        public ServiceUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
