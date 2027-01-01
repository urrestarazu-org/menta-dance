package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.BankTransferPayment;
import com.menta.bff.application.dto.PlanSummary;
import com.menta.bff.application.port.out.BillingApiClient;
import com.menta.bff.application.port.out.SubscriptionApiClient;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("SubscribeByBankTransferUseCase")
class SubscribeByBankTransferUseCaseImplTest {

    private static final String PLAN_ID = "00000000-0000-0000-0000-0000000000c1";
    private static final BankTransferPayment TRANSFER = new BankTransferPayment("pay-1", "0000003100010000000001",
            "menta.dance", "Menta Dance SRL", "30-12345678-9", new BigDecimal("4999.50"), "ARS", "SUB-pay-1");

    private final SubscriptionApiClient subscriptions = mock(SubscriptionApiClient.class);
    private final BillingApiClient billing = mock(BillingApiClient.class);
    private final SubscribeByBankTransferUseCase useCase =
            new SubscribeByBankTransferUseCaseImpl(subscriptions, billing);

    private static PlanSummary plan(String id, String name) {
        return new PlanSummary(id, name, "Un mes", new BigDecimal("4999.50"), "ARS", 30, false);
    }

    @Test
    @DisplayName("starts the transfer with a key of its own and words the amount like the class transfer")
    void start() {
        when(subscriptions.createBankTransferSubscription("token", PLAN_ID, "key-1-transfer")).thenReturn(TRANSFER);
        when(billing.getPlans()).thenReturn(List.of(plan("other", "Anual"), plan(PLAN_ID, "Plan Mensual")));

        SubscriptionTransferView view = useCase.start("token", PLAN_ID, "key-1");

        assertThat(view.planName()).isEqualTo("Plan Mensual");
        assertThat(view.instructions()).isEqualTo(BankTransferInstructionsView.of(TRANSFER));
        assertThat(view.instructions().amountLabel()).contains("4.999,50");
        assertThat(view.instructions().reference()).isEqualTo("SUB-pay-1");
        assertThat(view.instructions().paymentId()).isEqualTo("pay-1");
    }

    @Test
    @DisplayName("the transfer key is derived like the class transfer one, so it never replays an online checkout")
    void transferKey() {
        assertThat(SubscribeByBankTransferUseCaseImpl.transferKey("key-1")).isEqualTo("key-1-transfer");
    }

    @Test
    @DisplayName("an unknown plan or an unavailable catalog leaves the name out, never fails the started transfer")
    void planNameIsOptional() {
        when(subscriptions.createBankTransferSubscription("token", PLAN_ID, "key-1-transfer")).thenReturn(TRANSFER);
        when(billing.getPlans()).thenReturn(List.of(plan("other", "Anual")));
        assertThat(useCase.start("token", PLAN_ID, "key-1").planName()).isNull();

        doThrow(new BillingApiClient.ServiceUnavailableException("down")).when(billing).getPlans();
        assertThat(useCase.start("token", PLAN_ID, "key-1").instructions().paymentId()).isEqualTo("pay-1");

        doThrow(new BillingApiClient.NotFoundException("none")).when(billing).getPlans();
        assertThat(useCase.start("token", PLAN_ID, "key-1").planName()).isNull();
    }

    @Test
    @DisplayName("a documented failure reaches the caller and the catalog is never read")
    void failuresPropagate() {
        when(subscriptions.createBankTransferSubscription("token", PLAN_ID, "key-1-transfer"))
                .thenThrow(new SubscriptionApiClient.PaymentMethodNotAcceptedException("no transfer"));

        assertThatThrownBy(() -> useCase.start("token", PLAN_ID, "key-1"))
                .isInstanceOf(SubscriptionApiClient.PaymentMethodNotAcceptedException.class);
        verifyNoInteractions(billing);
    }
}
