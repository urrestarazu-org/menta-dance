package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.OwnPayment.Status;
import com.menta.bff.application.dto.PaymentProofFile;
import com.menta.bff.application.port.out.BillingApiClient;
import com.menta.bff.application.port.out.PaymentApiClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("Shared bank transfer steps: proof upload and payment status")
class PaymentStatusUseCasesTest {

    private static final String PAYMENT_ID = "00000000-0000-0000-0000-0000000000a1";

    private final PaymentApiClient payments = mock(PaymentApiClient.class);

    @Test
    @DisplayName("a proof goes to the shared payments port untouched")
    void submitProof() {
        PaymentProofFile proof = new PaymentProofFile("r.png", "image/png", new byte[] {1});

        new SubmitPaymentProofUseCaseImpl(payments).execute("token", PAYMENT_ID, proof);

        verify(payments).submitPaymentProof("token", PAYMENT_ID, proof);
    }

    @ParameterizedTest(name = "{0} reads as {1} ({2})")
    @CsvSource({
        "AWAITING_MANUAL_VERIFICATION, Pendiente de verificación, PENDING",
        "AWAITING_PROVIDER, Pendiente de pago, PENDING",
        "RECONCILIATION_REQUIRED, En revisión, PENDING",
        "COMPLETED, Aprobado, APPROVED",
        "REJECTED, Rechazado, REJECTED",
        "CANCELLED, Cancelado, CLOSED",
        "EXPIRED, Vencido, CLOSED",
        "UNKNOWN, Estado desconocido, PENDING"})
    void statusLabels(Status status, String label, PaymentStatusPageView.Outcome outcome) {
        when(payments.getPaymentStatus("token", PAYMENT_ID)).thenReturn(status);

        PaymentStatusPageView view = new GetPaymentStatusUseCaseImpl(payments).execute("token", PAYMENT_ID);

        assertThat(view.paymentId()).isEqualTo(PAYMENT_ID);
        assertThat(view.statusLabel()).isEqualTo(label);
        assertThat(view.outcome()).isEqualTo(outcome);
        assertThat(view.message()).isNotBlank().doesNotContain("activa").doesNotContain("pagado");
    }

    @ParameterizedTest(name = "every status has a tone: {0}")
    @EnumSource(Status.class)
    void everyStatusHasATone(Status status) {
        when(payments.getPaymentStatus("token", PAYMENT_ID)).thenReturn(status);

        assertThat(new GetPaymentStatusUseCaseImpl(payments).execute("token", PAYMENT_ID).tone()).isNotNull();
    }

    @Test
    @DisplayName("an approved payment is worded as approved, never as an active subscription")
    void approvedWording() {
        when(payments.getPaymentStatus("token", PAYMENT_ID)).thenReturn(Status.COMPLETED);

        PaymentStatusPageView view = new GetPaymentStatusUseCaseImpl(payments).execute("token", PAYMENT_ID);

        assertThat(view.tone()).isEqualTo(BadgeTone.SUCCESS);
        assertThat(view.message()).contains("aprobado");
    }

    @Test
    @DisplayName("the id is normalized before it goes upstream, and a non-UUID never leaves the BFF")
    void normalizesTheId() {
        when(payments.getPaymentStatus("token", PAYMENT_ID)).thenReturn(Status.REJECTED);

        assertThat(new GetPaymentStatusUseCaseImpl(payments).execute("token", " " + PAYMENT_ID.toUpperCase() + " ")
                .paymentId()).isEqualTo(PAYMENT_ID);

        PaymentApiClient untouched = mock(PaymentApiClient.class);
        assertThatThrownBy(() -> new GetPaymentStatusUseCaseImpl(untouched).execute("token", "../admin"))
                .isInstanceOf(BillingApiClient.NotFoundException.class);
        assertThatThrownBy(() -> new GetPaymentStatusUseCaseImpl(untouched).execute("token", null))
                .isInstanceOf(BillingApiClient.NotFoundException.class);
        verifyNoInteractions(untouched);
    }
}
