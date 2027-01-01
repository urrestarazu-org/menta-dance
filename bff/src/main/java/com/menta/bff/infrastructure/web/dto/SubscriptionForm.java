package com.menta.bff.infrastructure.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Form posted by the "Suscribirme" button of a plan on the plans page. {@code paymentMethod} comes
 * from the "Medio de pago" radio group (#362); absent means the online payment, as before the group
 * existed.
 */
@Data
public class SubscriptionForm {

    /** Value of the online payment option (Mercado Pago), the default. */
    public static final String MERCADO_PAGO = "MERCADO_PAGO";

    /** Value of the bank transfer option. */
    public static final String BANK_TRANSFER = "BANK_TRANSFER";

    @NotBlank
    @Size(max = 128)
    private String planId;

    @NotBlank
    @Size(max = 128)
    private String idempotencyKey;

    @Pattern(regexp = MERCADO_PAGO + "|" + BANK_TRANSFER)
    private String paymentMethod;

    /** Whether the student chose to pay by bank transfer. */
    public boolean isBankTransfer() {
        return BANK_TRANSFER.equals(paymentMethod);
    }
}
