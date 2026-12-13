package com.menta.billing.application.usecase;

import com.menta.billing.application.dto.ExceptionPurchaseItem;
import com.menta.billing.application.dto.ExceptionPurchasePage;
import com.menta.billing.application.port.in.ListExceptionPurchasesUseCase;
import com.menta.billing.application.port.out.PurchaseRepository;
import com.menta.shared.auth.UserIdentity;
import com.menta.shared.auth.UserIdentityPort;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * Reads the EXCEPTION inbox and names its buyers (#924): one query for the page and one batch lookup for every
 * distinct buyer, so the cost does not grow with the number of rows.
 */
@RequiredArgsConstructor
public class ListExceptionPurchasesUseCaseImpl implements ListExceptionPurchasesUseCase {

    private final PurchaseRepository purchaseRepository;
    private final UserIdentityPort userIdentityPort;

    @Override
    public ExceptionPurchasePage list(int page, int size) {
        ExceptionPurchasePage result = purchaseRepository.findInException(page, size);
        if (result.items().isEmpty()) {
            return result;
        }
        Set<UUID> buyers = result.items().stream().map(ExceptionPurchaseItem::userId).collect(Collectors.toSet());
        Map<UUID, UserIdentity> identities = userIdentityPort.identitiesOf(buyers);
        List<ExceptionPurchaseItem> items = result.items().stream().map(item -> {
            UserIdentity identity = identities.get(item.userId());
            return identity == null ? item : item.withBuyer(identity.displayName(), identity.email());
        }).toList();
        return new ExceptionPurchasePage(items, result.page(), result.size(), result.totalElements(),
            result.totalPages());
    }
}
