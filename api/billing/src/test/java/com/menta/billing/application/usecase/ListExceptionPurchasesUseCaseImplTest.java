package com.menta.billing.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.billing.application.dto.ExceptionPurchaseItem;
import com.menta.billing.application.dto.ExceptionPurchasePage;
import com.menta.billing.application.port.out.PurchaseRepository;
import com.menta.shared.auth.UserIdentity;
import com.menta.shared.auth.UserIdentityPort;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The inbox of purchases in exception names every buyer with one batch lookup (#924). */
class ListExceptionPurchasesUseCaseImplTest {

    private final PurchaseRepository purchaseRepository = mock(PurchaseRepository.class);
    private final UserIdentityPort userIdentity = mock(UserIdentityPort.class);
    private final ListExceptionPurchasesUseCaseImpl useCase =
        new ListExceptionPurchasesUseCaseImpl(purchaseRepository, userIdentity);

    private static ExceptionPurchaseItem item(UUID userId) {
        return new ExceptionPurchaseItem(UUID.randomUUID(), UUID.randomUUID(), userId, "PHYSICAL", "quote",
            new BigDecimal("100.00"), "ARS", Instant.parse("2026-11-20T23:30:00Z"), List.of("s-1"));
    }

    @Test
    void every_row_gets_its_buyer_from_one_batch_lookup() {
        UUID ana = UUID.randomUUID();
        UUID unknown = UUID.randomUUID();
        ExceptionPurchaseItem first = item(ana);
        ExceptionPurchaseItem second = item(ana);
        ExceptionPurchaseItem third = item(unknown);
        when(purchaseRepository.findInException(1, 5))
            .thenReturn(new ExceptionPurchasePage(List.of(first, second, third), 1, 5, 13, 3));
        when(userIdentity.identitiesOf(org.mockito.ArgumentMatchers.anyCollection()))
            .thenReturn(Map.of(ana, new UserIdentity("Ana Perez", "ana@example.com")));

        ExceptionPurchasePage page = useCase.list(1, 5);

        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(5);
        assertThat(page.totalElements()).isEqualTo(13);
        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.items()).extracting(ExceptionPurchaseItem::purchaseId)
            .containsExactly(first.purchaseId(), second.purchaseId(), third.purchaseId());
        assertThat(page.items().get(0).buyerName()).isEqualTo("Ana Perez");
        assertThat(page.items().get(1).buyerEmail()).isEqualTo("ana@example.com");
        assertThat(page.items().get(2).buyerName()).isNull();
        assertThat(page.items().get(2).buyerEmail()).isNull();
        assertThat(page.items().get(0).physicalSessionIds()).containsExactly("s-1");
        ArgumentCaptor<Collection<UUID>> asked = ArgumentCaptor.forClass(Collection.class);
        verify(userIdentity).identitiesOf(asked.capture());
        assertThat(asked.getValue()).containsExactlyInAnyOrder(ana, unknown);
    }

    @Test
    void an_empty_page_looks_nobody_up() {
        ExceptionPurchasePage empty = new ExceptionPurchasePage(List.of(), 0, 20, 0, 0);
        when(purchaseRepository.findInException(0, 20)).thenReturn(empty);

        assertThat(useCase.list(0, 20)).isEqualTo(empty);
        verifyNoInteractions(userIdentity);
    }
}
