package com.menta.bff.application.usecase;

/**
 * Use case that grants a trial subscription to an account (#371).
 *
 * <p>Part of Clean Architecture application layer. The Billing API decides; this only refuses what it would refuse
 * anyway, without calling it.
 * </p>
 */
public interface AssignTrialSubscriptionUseCase {

    /**
     * The longest trial, in days. A copy of {@code TrialGrant.MAX_TRIAL_DAYS} of the Billing API, which enforces it
     * (the BFF cannot depend on the API's modules): keep both equal. {@code AssignTrialFormTest} fails if the form's
     * pattern and {@link #TRIAL_DAYS_MESSAGE} stop matching this value.
     */
    int MAX_TRIAL_DAYS = 180;

    /** The one wording of the duration rule, for the form, the API's refusal and the use case's own check. */
    String TRIAL_DAYS_MESSAGE = "La prueba puede durar entre 1 y " + MAX_TRIAL_DAYS + " días.";

    /** Same bound as the Billing API's reason columns ({@code VARCHAR(500)}). */
    int REASON_MAX_LENGTH = 500;

    /**
     * Grants the trial.
     *
     * @param accessToken caller's access token
     * @param userId      identifier of the account, as it came in the path
     * @param planId      identifier of the plan, as submitted
     * @param days        duration in days
     * @param reason      why it is granted, as submitted; never logged
     * @return how the attempt ended
     */
    AssignTrialResult execute(String accessToken, String userId, String planId, int days, String reason);
}
