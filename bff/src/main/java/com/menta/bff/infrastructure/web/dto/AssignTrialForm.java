package com.menta.bff.infrastructure.web.dto;

import com.menta.bff.application.usecase.AssignTrialSubscriptionUseCase;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Form of the trial grant, {@code /gestion/usuarios/{id}/suscripciones/prueba} (#371).
 *
 * <p>The constraints give Spanish field errors without a round trip; the Billing API stays authoritative. The
 * duration must be a whole number from 1 to {@link AssignTrialSubscriptionUseCase#MAX_TRIAL_DAYS}, the API's
 * maximum ({@code TrialGrant.MAX_TRIAL_DAYS}); {@link #TRIAL_DAYS_PATTERN} spells that range because Bean
 * Validation needs a literal, and {@code AssignTrialFormTest} fails if it drifts from the constant. The reason is
 * free text of the administrator: it is never logged.
 * </p>
 */
@Getter
@NoArgsConstructor
public class AssignTrialForm {

    /** Exactly the whole numbers from 1 to 180, without sign or leading zeros. */
    static final String TRIAL_DAYS_PATTERN = "[1-9]|[1-9][0-9]|1[0-7][0-9]|180";

    @NotBlank(message = "Elegí un plan")
    private String planId;

    @NotNull(message = AssignTrialSubscriptionUseCase.TRIAL_DAYS_MESSAGE)
    @Pattern(regexp = TRIAL_DAYS_PATTERN, message = AssignTrialSubscriptionUseCase.TRIAL_DAYS_MESSAGE)
    private String days;

    @NotBlank(message = "Ingresá el motivo")
    @Size(max = AssignTrialSubscriptionUseCase.REASON_MAX_LENGTH,
            message = "El motivo no puede superar los 500 caracteres")
    private String reason;

    /**
     * Stores the plan without surrounding whitespace.
     *
     * @param planId the submitted plan id, possibly null
     */
    public void setPlanId(String planId) {
        this.planId = planId == null ? null : planId.strip();
    }

    /**
     * Stores the duration without surrounding whitespace.
     *
     * @param days the submitted duration, possibly null
     */
    public void setDays(String days) {
        this.days = days == null ? null : days.strip();
    }

    /**
     * Stores the reason without surrounding whitespace.
     *
     * @param reason the submitted reason, possibly null
     */
    public void setReason(String reason) {
        this.reason = reason == null ? null : reason.strip();
    }

    /** The duration as a number; only once the form is valid. */
    public int daysValue() {
        return Integer.parseInt(days);
    }
}
