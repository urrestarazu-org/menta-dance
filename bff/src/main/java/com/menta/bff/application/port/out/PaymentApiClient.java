package com.menta.bff.application.port.out;

import com.menta.bff.application.dto.OwnPayment;
import com.menta.bff.application.dto.PaymentProofFile;
import java.util.List;

/**
 * Port for the student's own payments in the Billing API (#363): the list, the status of one payment
 * and the proof of a bank transfer. Kept apart from {@link BillingApiClient} (public plans, no access
 * token at all), from {@link SubscriptionApiClient} (the subscription itself) and from
 * {@link PhysicalPurchaseApiClient} (the class purchase): a transfer started for a class (#553) or for a
 * plan (#362) is the same payment here.
 *
 * <p>Every call sends {@code Authorization: Bearer <accessToken>}; neither the token nor a proof file
 * is ever logged. The API answers 404 for a payment that is not the caller's (never 403), which is the
 * ownership check.
 * </p>
 */
public interface PaymentApiClient {

    /**
     * Lists the caller's payments ({@code GET /api/v1/billing/payments/me?limit=}).
     *
     * <p>Fails closed on every outcome that is not a usable 200: the history page only shows a
     * notice, so no status is told apart from another.
     * </p>
     *
     * @param accessToken caller's access token; must not be {@code null}
     * @param limit       most payments to return, 1 to 100
     * @return the payments, newest first; empty when there is none
     * @throws BillingApiClient.ServiceUnavailableException on any non-2xx answer, an unreadable or
     *         incomplete body, a timeout or a transport error
     */
    List<OwnPayment> listOwnPayments(String accessToken, int limit);

    /**
     * Reads the status of one of the caller's payments ({@code GET /api/v1/billing/payments/{paymentId}}).
     *
     * @param accessToken caller's access token
     * @param paymentId   payment to read, a UUID
     * @return the upstream status; a value this BFF does not know is {@link OwnPayment.Status#UNKNOWN}
     * @throws BillingApiClient.NotFoundException if the payment does not exist or is not the caller's (404)
     * @throws BillingApiClient.ServiceUnavailableException on any other non-2xx answer, a body without a
     *         status, a timeout or a transport error
     */
    OwnPayment.Status getPaymentStatus(String accessToken, String paymentId);

    /**
     * Uploads the proof of a transfer ({@code POST /api/v1/billing/payments/{paymentId}/proof},
     * multipart field {@code file}). The file is forwarded as received and never kept. The upstream
     * answers 404 for a payment that is not the caller's or no longer awaits verification.
     *
     * @param accessToken caller's access token
     * @param paymentId   bank transfer payment the proof belongs to
     * @param proof       the file
     * @throws ProofRejectedException if the upstream rejects the file (400)
     * @throws TooManyProofsException if the upload budget of the payment is spent (429)
     * @throws BillingApiClient.NotFoundException if the payment is unknown, foreign or not awaiting a proof
     * @throws BillingApiClient.ServiceUnavailableException on any other outcome
     */
    void submitPaymentProof(String accessToken, String paymentId, PaymentProofFile proof);

    /** Base of the failures this port defines, so adapters can tell them from transport errors. */
    abstract class PaymentFailureException extends RuntimeException {
        protected PaymentFailureException(String message) {
            super(message);
        }
    }

    /** The upstream rejected the proof file: wrong type, too big, empty or unreadable (400). */
    class ProofRejectedException extends PaymentFailureException {
        public ProofRejectedException(String message) {
            super(message);
        }
    }

    /** The proof upload budget of the payment is spent (429). */
    class TooManyProofsException extends PaymentFailureException {
        public TooManyProofsException(String message) {
            super(message);
        }
    }
}
