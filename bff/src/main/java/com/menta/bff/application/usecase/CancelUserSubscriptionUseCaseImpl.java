package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.UserSubscription;
import com.menta.bff.application.port.out.AdminBillingApiClient;
import com.menta.bff.application.port.out.AdminBillingApiClient.SubscriptionRefusalException;
import com.menta.bff.application.usecase.CancelUserSubscriptionResult.Outcome;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of {@link CancelUserSubscriptionUseCase} (#371).
 *
 * <p>The API cancels by subscription id alone, so the subscription is first looked up among the account's own: an
 * address that pairs an account with someone else's subscription cancels nothing, and the confirmation never names
 * the wrong account. A failure is logged by its class or code only: neither the token, the ids nor the reason may
 * reach a log.
 * </p>
 */
@Slf4j
@RequiredArgsConstructor
public class CancelUserSubscriptionUseCaseImpl implements CancelUserSubscriptionUseCase {

    private final AdminBillingApiClient adminBillingApiClient;
    private final ZoneId displayZone;

    @Override
    public CancelUserSubscriptionResult execute(
            String accessToken, String userId, String subscriptionId, String reason) {
        if (accessToken == null || accessToken.isBlank()) {
            return CancelUserSubscriptionResult.of(Outcome.UNAVAILABLE);
        }
        String accountId = UuidFormat.normalize(userId);
        String id = UuidFormat.normalize(subscriptionId);
        if (accountId == null || id == null) {
            return CancelUserSubscriptionResult.of(Outcome.NOT_CANCELLABLE);
        }
        String cleanReason = reason == null ? "" : reason.strip();
        if (cleanReason.isEmpty() || cleanReason.length() > AssignTrialSubscriptionUseCase.REASON_MAX_LENGTH) {
            return CancelUserSubscriptionResult.of(Outcome.INVALID);
        }
        try {
            if (!isCancellableOf(adminBillingApiClient.listUserSubscriptions(accessToken, accountId), id)) {
                return CancelUserSubscriptionResult.of(Outcome.NOT_CANCELLABLE);
            }
            return CancelUserSubscriptionResult.cancelled(ManagementDates.day(
                    adminBillingApiClient.cancelSubscription(accessToken, id, cleanReason), displayZone));
        } catch (SubscriptionRefusalException e) {
            return refused(e.getCode());
        } catch (AdminBillingApiClient.ServiceUnavailableException e) {
            log.warn("Subscription cancellation unavailable: {}", e.getClass().getSimpleName());
            return CancelUserSubscriptionResult.of(Outcome.UNAVAILABLE);
        }
    }

    private static boolean isCancellableOf(List<UserSubscription> subscriptions, String id) {
        return subscriptions.stream()
                .anyMatch(subscription -> id.equalsIgnoreCase(subscription.id()) && subscription.cancellable());
    }

    private static CancelUserSubscriptionResult refused(SubscriptionRefusalException.Code code) {
        Outcome outcome = switch (code) {
            case SUBSCRIPTION_NOT_FOUND -> Outcome.NOT_CANCELLABLE;
            case SUBSCRIPTION_CONFLICT -> Outcome.CONFLICT;
            case INVALID_REQUEST -> Outcome.INVALID;
            default -> Outcome.UNAVAILABLE;
        };
        if (outcome == Outcome.INVALID || outcome == Outcome.UNAVAILABLE) {
            log.warn("Subscription cancellation refused by the Billing API: {}", code);
        }
        return CancelUserSubscriptionResult.of(outcome);
    }
}
