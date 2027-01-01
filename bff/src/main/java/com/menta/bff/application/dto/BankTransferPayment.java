package com.menta.bff.application.dto;

import java.math.BigDecimal;

/**
 * A bank transfer payment just started, for a physical class quote or a subscription plan: where to
 * send the money and the reference to quote. The Billing API returns the same instructions for both.
 *
 * @param paymentId payment identifier (UUID text), the one the proof of transfer is uploaded to
 * @param cbu       destination account number
 * @param alias     destination account alias
 * @param holder    account holder
 * @param cuit      account holder tax id
 * @param amount    amount to transfer
 * @param currency  ISO 4217 currency of the amount
 * @param reference reference the student must include so the payment can be matched
 */
public record BankTransferPayment(
        String paymentId,
        String cbu,
        String alias,
        String holder,
        String cuit,
        BigDecimal amount,
        String currency,
        String reference) {
}
