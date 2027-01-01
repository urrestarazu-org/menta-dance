package com.menta.bff.application.usecase;

/**
 * Use case that reads the plans a trial can be granted on (#371).
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface ListTrialPlansUseCase {

    /**
     * Reads the current plans.
     *
     * @return the plans; unavailable, never an exception, when the catalog cannot be read
     */
    TrialPlansView execute();
}
