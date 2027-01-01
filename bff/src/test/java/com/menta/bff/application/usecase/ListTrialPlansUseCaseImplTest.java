package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.PlanSummary;
import com.menta.bff.application.port.out.BillingApiClient;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("ListTrialPlansUseCaseImpl")
class ListTrialPlansUseCaseImplTest {

    private final BillingApiClient client = mock(BillingApiClient.class);
    private final ListTrialPlansUseCaseImpl useCase = new ListTrialPlansUseCaseImpl(client);

    private static PlanSummary plan(String id, String name) {
        return new PlanSummary(id, name, "Descripción", new BigDecimal("100"), "ARS", 30, false);
    }

    @Test
    @DisplayName("offers the catalog's plans in its order, as select options")
    void offersThePlans() {
        when(client.getPlans()).thenReturn(List.of(plan("p-2", "Plan Anual"), plan("p-1", "Plan Mensual")));

        TrialPlansView view = useCase.execute();

        assertThat(view.unavailable()).isFalse();
        assertThat(view.options()).containsExactly(entry("p-2", "Plan Anual"), entry("p-1", "Plan Mensual"));
    }

    @Test
    @DisplayName("an empty catalog is an available, empty list")
    void emptyCatalog() {
        when(client.getPlans()).thenReturn(List.of());

        TrialPlansView view = useCase.execute();

        assertThat(view.plans()).isEmpty();
        assertThat(view.unavailable()).isFalse();
    }

    @Test
    @DisplayName("a catalog that cannot be read is unavailable")
    void unavailableCatalog() {
        when(client.getPlans()).thenThrow(new BillingApiClient.ServiceUnavailableException("down"));
        assertThat(useCase.execute().unavailable()).isTrue();

        doThrow(new BillingApiClient.NotFoundException("none")).when(client).getPlans();
        assertThat(useCase.execute().unavailable()).isTrue();
    }
}
