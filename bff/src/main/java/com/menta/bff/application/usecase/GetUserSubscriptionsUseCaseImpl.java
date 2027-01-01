package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.SubscriptionHistoryEntry;
import com.menta.bff.application.dto.UserSubscription;
import com.menta.bff.application.port.out.AdminBillingApiClient;
import com.menta.bff.application.usecase.UserSubscriptionLookup.Outcome;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of {@link GetUserSubscriptionsUseCase} (#371). Words each subscription: plan name, type and status
 * labels, and its first and last day in the academy's zone, like the account's own dates on the detail page. A
 * failure is logged by its class only: neither the token nor any identifier may reach a log.
 */
@Slf4j
@RequiredArgsConstructor
public class GetUserSubscriptionsUseCaseImpl implements GetUserSubscriptionsUseCase {

    static final String NO_PLAN = "Plan no disponible";
    static final String NO_DATE = "Sin fecha";

    private final AdminBillingApiClient adminBillingApiClient;
    private final ZoneId displayZone;

    @Override
    public UserSubscriptionsView execute(String accessToken, String userId) {
        List<UserSubscription> subscriptions = read(accessToken, UuidFormat.normalize(userId));
        if (subscriptions == null) {
            return UserSubscriptionsView.unavailableView();
        }
        return new UserSubscriptionsView(subscriptions.stream().map(this::toRow).toList(), false);
    }

    @Override
    public UserSubscriptionLookup find(String accessToken, String userId, String subscriptionId) {
        String accountId = UuidFormat.normalize(userId);
        String id = UuidFormat.normalize(subscriptionId);
        if (accountId == null || id == null) {
            return UserSubscriptionLookup.of(Outcome.NOT_FOUND);
        }
        List<UserSubscription> subscriptions = read(accessToken, accountId);
        if (subscriptions == null) {
            return UserSubscriptionLookup.of(Outcome.UNAVAILABLE);
        }
        return subscriptions.stream().filter(subscription -> id.equalsIgnoreCase(subscription.id())).findFirst()
                .map(subscription -> subscription.cancellable()
                        ? new UserSubscriptionLookup(Outcome.FOUND, toRow(subscription))
                        : UserSubscriptionLookup.of(Outcome.NOT_CANCELLABLE))
                .orElseGet(() -> UserSubscriptionLookup.of(Outcome.NOT_FOUND));
    }

    /** The account's subscriptions, or {@code null} when they cannot be read. */
    private List<UserSubscription> read(String accessToken, String accountId) {
        if (accessToken == null || accessToken.isBlank() || accountId == null) {
            return null;
        }
        try {
            return adminBillingApiClient.listUserSubscriptions(accessToken, accountId);
        } catch (AdminBillingApiClient.SubscriptionRefusalException
                 | AdminBillingApiClient.ServiceUnavailableException e) {
            log.warn("User subscriptions unavailable: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    private UserSubscriptionsView.Row toRow(UserSubscription subscription) {
        return new UserSubscriptionsView.Row(subscription.id(),
                subscription.planName() == null || subscription.planName().isBlank()
                        ? NO_PLAN : subscription.planName(),
                typeLabel(subscription.type()), HistoryLabels.subscriptionStatus(subscription.status()),
                HistoryLabels.subscriptionTone(subscription.status()), day(subscription.startDate()),
                dayLabel(subscription.startDate()), day(subscription.endDate()), dayLabel(subscription.endDate()),
                subscription.cancellable(), occupiesSlot(subscription.status()));
    }

    static String typeLabel(SubscriptionHistoryEntry.Type type) {
        return switch (type) {
            case TRIAL -> "Prueba";
            case PAID -> "Paga";
            case UNKNOWN -> "Tipo desconocido";
        };
    }

    private static boolean occupiesSlot(SubscriptionHistoryEntry.Status status) {
        return status == SubscriptionHistoryEntry.Status.PENDING || status == SubscriptionHistoryEntry.Status.ACTIVE;
    }

    private LocalDate day(Instant instant) {
        return instant == null ? null : instant.atZone(displayZone).toLocalDate();
    }

    private String dayLabel(Instant instant) {
        return instant == null ? NO_DATE : ManagementDates.day(instant, displayZone);
    }
}
