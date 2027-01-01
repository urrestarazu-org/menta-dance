package com.menta.bff.infrastructure.web.dto;

import com.menta.bff.application.usecase.AssignTrialSubscriptionUseCase;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Form of the administrator's cancellation of a subscription,
 * {@code POST /gestion/usuarios/{id}/suscripciones/{subscriptionId}/anular} (#371): the reason the Billing API
 * requires and audits. It is free text of the administrator: it is never logged.
 */
@Getter
@NoArgsConstructor
public class CancelUserSubscriptionForm {

    @NotBlank(message = "Ingresá el motivo de la anulación")
    @Size(max = AssignTrialSubscriptionUseCase.REASON_MAX_LENGTH,
            message = "El motivo no puede superar los 500 caracteres")
    private String reason;

    /**
     * Stores the reason without surrounding whitespace.
     *
     * @param reason the submitted reason, possibly null
     */
    public void setReason(String reason) {
        this.reason = reason == null ? null : reason.strip();
    }
}
