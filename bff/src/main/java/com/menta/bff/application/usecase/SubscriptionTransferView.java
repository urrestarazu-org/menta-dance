package com.menta.bff.application.usecase;

/**
 * View model of a subscription paid by bank transfer (#362): the shared transfer instructions plus
 * the name of the plan being paid.
 *
 * @param instructions where to transfer, the amount and the reference, as the Billing API returned them
 * @param planName     name of the plan, {@code null} when the public catalog could not tell it
 */
public record SubscriptionTransferView(BankTransferInstructionsView instructions, String planName) {
}
