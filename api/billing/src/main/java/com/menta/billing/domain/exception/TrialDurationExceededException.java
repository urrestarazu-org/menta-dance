package com.menta.billing.domain.exception;

import com.menta.billing.domain.model.TrialGrant;
import com.menta.shared.domain.exceptions.BusinessException;

/**
 * A new trial grant asks for more days than {@link TrialGrant#MAX_TRIAL_DAYS} (#371).
 *
 * <p>Only new grants are checked: grants persisted before the rule existed keep loading whatever their
 * length, because {@link TrialGrant}'s constructor does not enforce the maximum.</p>
 */
public class TrialDurationExceededException extends BusinessException {

    private static final String ERROR_CODE = "TRIAL_DURATION_EXCEEDED";

    public TrialDurationExceededException(int days) {
        super(ERROR_CODE, "Trial of " + days + " days exceeds the maximum of " + TrialGrant.MAX_TRIAL_DAYS);
    }

    /** The maximum the request exceeded, for the response. */
    public int getMaxDays() {
        return TrialGrant.MAX_TRIAL_DAYS;
    }
}
