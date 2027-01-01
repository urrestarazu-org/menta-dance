package com.menta.bff.application.usecase;

/**
 * View model of the payment status page: the status as text, never only as a color, and what it
 * means for the student. It only reports what the Billing API says.
 *
 * @param paymentId   the payment, a normalized UUID
 * @param statusLabel the status in Spanish
 * @param message     what the status means and what to do next
 * @param tone        weight of the status badge
 * @param outcome     which follow-up the page offers
 */
public record PaymentStatusPageView(
        String paymentId, String statusLabel, String message, BadgeTone tone, Outcome outcome) {

    /** The follow-up a status leads to. */
    public enum Outcome {
        /** Still waiting for the provider, the verification or a review: come back later. */
        PENDING,
        /** The payment was approved: go on to the content. */
        APPROVED,
        /** The payment was rejected: try again. */
        REJECTED,
        /** The payment was cancelled or expired: start a new one. */
        CLOSED
    }
}
