package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.BankTransferPayment;

/**
 * View model for the bank transfer instructions page, shared by the class purchase (#553) and the
 * subscription (#362).
 *
 * @param paymentId   payment the proof of transfer is uploaded to
 * @param cbu         destination account number
 * @param alias       destination account alias
 * @param holder      account holder
 * @param cuit        account holder tax id
 * @param amountLabel amount formatted for es-AR with its currency
 * @param reference   reference to include in the transfer
 */
public record BankTransferInstructionsView(
        String paymentId, String cbu, String alias, String holder, String cuit, String amountLabel,
        String reference) {

    /**
     * Words a transfer as the page shows it; only the amount is formatted, every other field is kept
     * as the Billing API returned it.
     *
     * @param transfer the started transfer
     * @return its view model
     */
    public static BankTransferInstructionsView of(BankTransferPayment transfer) {
        return new BankTransferInstructionsView(transfer.paymentId(), transfer.cbu(), transfer.alias(),
                transfer.holder(), transfer.cuit(), ClassLabels.amount(transfer.amount(), transfer.currency()),
                transfer.reference());
    }
}
