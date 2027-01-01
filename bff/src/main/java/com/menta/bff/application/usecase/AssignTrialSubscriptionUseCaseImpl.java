package com.menta.bff.application.usecase;

import com.menta.bff.application.port.out.AdminBillingApiClient;
import com.menta.bff.application.port.out.AdminBillingApiClient.SubscriptionRefusalException;
import com.menta.bff.application.usecase.AssignTrialResult.Outcome;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of {@link AssignTrialSubscriptionUseCase} (#371). Refuses locally what can never be sent (a
 * missing token, an id that is not a UUID, a duration outside 1 to {@link #MAX_TRIAL_DAYS}, a blank or overlong
 * reason) and translates the API's refusals into results. A failure is logged by its class or code only: neither the
 * token, the ids nor the reason may reach a log.
 */
@Slf4j
@RequiredArgsConstructor
public class AssignTrialSubscriptionUseCaseImpl implements AssignTrialSubscriptionUseCase {

    private final AdminBillingApiClient adminBillingApiClient;
    private final ZoneId displayZone;

    @Override
    public AssignTrialResult execute(String accessToken, String userId, String planId, int days, String reason) {
        if (accessToken == null || accessToken.isBlank()) {
            return AssignTrialResult.of(Outcome.UNAVAILABLE);
        }
        String accountId = UuidFormat.normalize(userId);
        if (accountId == null) {
            return AssignTrialResult.of(Outcome.USER_NOT_FOUND);
        }
        String plan = UuidFormat.normalize(planId);
        if (plan == null) {
            return AssignTrialResult.of(Outcome.PLAN_NOT_AVAILABLE);
        }
        if (days < 1 || days > MAX_TRIAL_DAYS) {
            return AssignTrialResult.of(Outcome.DURATION_OUT_OF_RANGE);
        }
        String cleanReason = reason == null ? "" : reason.strip();
        if (cleanReason.isEmpty() || cleanReason.length() > REASON_MAX_LENGTH) {
            return AssignTrialResult.of(Outcome.INVALID);
        }
        try {
            return AssignTrialResult.assigned(ManagementDates.day(
                    adminBillingApiClient.assignTrialSubscription(accessToken, accountId, plan, days, cleanReason),
                    displayZone));
        } catch (SubscriptionRefusalException e) {
            return refused(e.getCode());
        } catch (AdminBillingApiClient.ServiceUnavailableException e) {
            log.warn("Trial grant unavailable: {}", e.getClass().getSimpleName());
            return AssignTrialResult.of(Outcome.UNAVAILABLE);
        }
    }

    private static AssignTrialResult refused(SubscriptionRefusalException.Code code) {
        return AssignTrialResult.of(switch (code) {
            case USER_NOT_FOUND -> Outcome.USER_NOT_FOUND;
            case PLAN_NOT_AVAILABLE -> Outcome.PLAN_NOT_AVAILABLE;
            case TRIAL_DURATION_EXCEEDED -> Outcome.DURATION_OUT_OF_RANGE;
            case SUBSCRIPTION_ALREADY_ACTIVE -> Outcome.ALREADY_ACTIVE;
            case SUBSCRIPTION_CONFLICT -> Outcome.CONFLICT;
            case INVALID_REQUEST -> logged(code, Outcome.INVALID);
            case SUBSCRIPTION_NOT_FOUND -> logged(code, Outcome.UNAVAILABLE);
        });
    }

    /** A refusal the form cannot explain better: the code is logged, nothing else. */
    private static Outcome logged(SubscriptionRefusalException.Code code, Outcome outcome) {
        log.warn("Trial grant refused by the Billing API: {}", code);
        return outcome;
    }
}
