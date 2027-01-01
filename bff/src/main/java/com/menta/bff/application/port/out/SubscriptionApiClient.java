package com.menta.bff.application.port.out;

import com.menta.bff.application.dto.BankTransferPayment;
import com.menta.bff.application.dto.CancelledSubscription;
import com.menta.bff.application.dto.CurrentSubscription;
import com.menta.bff.application.dto.SubscriptionCheckout;
import com.menta.bff.application.dto.SubscriptionHistoryEntry;
import java.time.Instant;
import java.util.List;

/**
 * Port for the authenticated subscription endpoints of the Billing API. Kept apart from
 * {@link BillingApiClient} on purpose: that port promises its public plans call has no
 * access-token parameter at all, and these calls need one.
 *
 * <p>Every method sends {@code Authorization: Bearer <accessToken>}; the token is never logged.
 * Failures are closed: anything that is not a documented answer surfaces as
 * {@link BillingApiClient.ServiceUnavailableException}.
 * </p>
 */
public interface SubscriptionApiClient {

    /**
     * Reads the caller's current subscription ({@code GET /api/v1/billing/subscriptions/me}).
     *
     * @param accessToken caller's access token
     * @return the current subscription; {@link CurrentSubscription.None} on 404 {@code NO_SUBSCRIPTION}
     * @throws BillingApiClient.ServiceUnavailableException on any other outcome: 404 with another
     *         code, 401, 429, 5xx, an unexpected or incomplete answer, or a transport error
     */
    CurrentSubscription getCurrentSubscription(String accessToken);

    /**
     * Lists every subscription of the caller ({@code GET /api/v1/billing/subscriptions/me/history}),
     * in any state, cancelled ones included (#363).
     *
     * @param accessToken caller's access token
     * @return the subscriptions, newest first; empty when there is none
     * @throws BillingApiClient.ServiceUnavailableException on any non-2xx answer, an unreadable or
     *         incomplete body, a timeout or a transport error
     */
    List<SubscriptionHistoryEntry> listSubscriptionHistory(String accessToken);

    /**
     * Starts a Mercado Pago payment for a plan ({@code POST /api/v1/billing/subscriptions}).
     * Repeating the same idempotency key returns the original checkout.
     *
     * @param accessToken    caller's access token
     * @param planId         plan to subscribe to
     * @param idempotencyKey caller-chosen key, 1 to 128 characters
     * @return the payment id and the provider checkout URL
     * @throws SubscriptionAlreadyActiveException if the student already holds a subscription (409)
     * @throws SubscriptionConflictException      if the subscription changed concurrently (other 409)
     * @throws PlanNotAvailableException          if the plan cannot be subscribed to (422)
     * @throws InvalidRequestException            if the upstream rejects the request (400)
     * @throws BillingApiClient.ServiceUnavailableException on any other outcome, including 404 and
     *         an incomplete answer
     */
    SubscriptionCheckout createSubscriptionCheckout(String accessToken, String planId, String idempotencyKey);

    /**
     * Starts a bank transfer payment for a plan ({@code POST /api/v1/billing/subscriptions} with
     * {@code BANK_TRANSFER}, #362). Repeating the same idempotency key returns the original payment.
     * The subscription stays pending until the Billing API verifies the transfer: nothing is
     * activated here.
     *
     * @param accessToken    caller's access token
     * @param planId         plan to subscribe to
     * @param idempotencyKey caller-chosen key, 1 to 128 characters
     * @return the payment id and the transfer instructions, amount included
     * @throws SubscriptionAlreadyActiveException if the student already holds a subscription (409)
     * @throws SubscriptionConflictException      if the subscription changed concurrently (other 409)
     * @throws PlanNotAvailableException          if the plan cannot be subscribed to (422)
     * @throws PaymentMethodNotAcceptedException  if the plan does not accept bank transfers (422)
     * @throws TooManyTransfersException          if the daily transfer budget is spent (429)
     * @throws InvalidRequestException            if the upstream rejects the request (400, other 422)
     * @throws BillingApiClient.ServiceUnavailableException on any other outcome, including 404 and an
     *         answer without instructions or amount
     */
    BankTransferPayment createBankTransferSubscription(String accessToken, String planId, String idempotencyKey);

    /**
     * Cancels the caller's own {@code ACTIVE} subscription ({@code DELETE /api/v1/billing/subscriptions/me}).
     * The renewal stops; the access lasts until the end of the paid period. Never retried here: the caller
     * decides, because the call is not idempotent from the student's point of view.
     *
     * @param accessToken caller's access token
     * @return when the access ends
     * @throws NoCancellableSubscriptionException if there is no {@code ACTIVE} subscription to cancel (404)
     * @throws SubscriptionConflictException      if the subscription changed concurrently (409)
     * @throws BillingApiClient.ServiceUnavailableException on any other outcome: 401, any other 4xx or 5xx,
     *         an unreadable or incomplete body, a timeout or a transport error
     */
    CancelledSubscription cancelSubscription(String accessToken);

    /** Base of the failures this port defines, so adapters can tell them from transport errors. */
    abstract class SubscriptionFailureException extends RuntimeException {
        protected SubscriptionFailureException(String message) {
            super(message);
        }
    }

    /**
     * The student already holds a subscription (409 {@code SUBSCRIPTION_ALREADY_ACTIVE}).
     */
    class SubscriptionAlreadyActiveException extends SubscriptionFailureException {

        private final transient Instant currentEndDate;

        /**
         * Creates the failure.
         *
         * @param message        diagnostic text, never shown to the student
         * @param currentEndDate end of the blocking subscription, {@code null} when it has none yet
         */
        public SubscriptionAlreadyActiveException(String message, Instant currentEndDate) {
            super(message);
            this.currentEndDate = currentEndDate;
        }

        /** End of the blocking subscription, or {@code null} when still pending payment. */
        public Instant currentEndDate() {
            return currentEndDate;
        }
    }

    /** The subscription changed while it was being processed (409 {@code SUBSCRIPTION_CONFLICT}). */
    class SubscriptionConflictException extends SubscriptionFailureException {
        public SubscriptionConflictException(String message) {
            super(message);
        }
    }

    /** The caller has no {@code ACTIVE} subscription to cancel (404 {@code SUBSCRIPTION_NOT_FOUND}). */
    class NoCancellableSubscriptionException extends SubscriptionFailureException {
        public NoCancellableSubscriptionException(String message) {
            super(message);
        }
    }

    /** The plan does not exist or is inactive (422 {@code PLAN_NOT_AVAILABLE}). */
    class PlanNotAvailableException extends SubscriptionFailureException {
        public PlanNotAvailableException(String message) {
            super(message);
        }
    }

    /** The plan does not accept the requested payment method (422 {@code PAYMENT_METHOD_NOT_ACCEPTED}). */
    class PaymentMethodNotAcceptedException extends SubscriptionFailureException {
        public PaymentMethodNotAcceptedException(String message) {
            super(message);
        }
    }

    /** The daily budget of bank transfer subscriptions of the student is spent (429). */
    class TooManyTransfersException extends SubscriptionFailureException {
        public TooManyTransfersException(String message) {
            super(message);
        }
    }

    /** The upstream rejected the request as malformed or inconsistent (400, other 422). */
    class InvalidRequestException extends SubscriptionFailureException {
        public InvalidRequestException(String message) {
            super(message);
        }
    }
}
