package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.ExceptionPurchaseDetail;
import com.menta.bff.application.dto.PaymentModality;
import com.menta.bff.application.dto.PaymentStatusType;
import com.menta.bff.application.port.out.AdminBillingApiClient;
import com.menta.bff.application.port.out.AdminBillingApiClient.PaymentRefusalException;
import com.menta.bff.application.port.out.AdminBillingApiClient.PaymentRefusalException.Code;
import com.menta.bff.application.port.out.AdminBillingApiClient.ServiceUnavailableException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("GetExceptionPurchaseUseCase")
class GetExceptionPurchaseUseCaseImplTest {

    private static final String TOKEN = "access-token-abc";
    private static final String PURCHASE_ID = "7a1b2c3d-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String USER_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";

    @Mock
    private AdminBillingApiClient adminBillingApiClient;

    private GetExceptionPurchaseUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new GetExceptionPurchaseUseCaseImpl(
                adminBillingApiClient, ZoneId.of("America/Argentina/Buenos_Aires"));
    }

    private static ExceptionPurchaseDetail detail(String buyerName, String purchaseType, String method,
            PaymentStatusType status, Instant changedAt, String providerId, boolean hasProof,
            List<ExceptionPurchaseDetail.AffectedSession> sessions) {
        return new ExceptionPurchaseDetail(PURCHASE_ID, "pay-1", USER_ID, buyerName, "ana@example.com",
                PaymentModality.PHYSICAL, purchaseType, "Salsa inicial", new BigDecimal("1234567.5"), "ARS", method,
                status, changedAt, providerId, Instant.parse("2026-11-21T02:30:00Z"), hasProof, sessions);
    }

    @Test
    @DisplayName("words the whole purchase for the page: student, purchase, payment, classes and the missing reason")
    void wordsThePurchase() {
        when(adminBillingApiClient.getPurchaseInException(TOKEN, PURCHASE_ID)).thenReturn(detail("Ana Pérez",
                "MONTHLY", "BANK_TRANSFER", PaymentStatusType.COMPLETED, Instant.parse("2026-11-21T02:45:00Z"),
                "prov-1", true, List.of(
                        new ExceptionPurchaseDetail.AffectedSession("s-1", "Salsa inicial",
                                Instant.parse("2026-11-28T22:00:00Z")),
                        new ExceptionPurchaseDetail.AffectedSession("s-2", null, null))));

        ExceptionPurchaseDetailView view = useCase.execute(TOKEN, PURCHASE_ID);

        assertThat(view.purchaseId()).isEqualTo(PURCHASE_ID);
        assertThat(view.studentLabel()).isEqualTo("Ana Pérez");
        assertThat(view.studentEmail()).isEqualTo("ana@example.com");
        assertThat(view.studentUserId()).isEqualTo(USER_ID);
        assertThat(view.studentLinkable()).isTrue();
        assertThat(view.modalityLabel()).isEqualTo("Presencial");
        assertThat(view.purchaseType()).isEqualTo("Mensual");
        assertThat(view.itemLabel()).isEqualTo("Salsa inicial");
        assertThat(view.amountLabel()).isEqualTo("1.234.567,50 ARS");
        assertThat(view.createdLabel()).isEqualTo("20 de noviembre de 2026, 23:30");
        assertThat(view.createdAt()).isEqualTo(Instant.parse("2026-11-21T02:30:00Z"));
        assertThat(view.paymentId()).isEqualTo("pay-1");
        assertThat(view.methodLabel()).isEqualTo("Transferencia");
        assertThat(view.statusLabel()).isEqualTo("Aprobado");
        assertThat(view.statusChangedLabel()).isEqualTo("20 de noviembre de 2026, 23:45");
        assertThat(view.providerLabel()).isEqualTo("prov-1");
        assertThat(view.hasProof()).isTrue();
        assertThat(view.reasonLabel()).isEqualTo("El sistema todavía no registra el motivo de la excepción.");
        assertThat(view.hasSessions()).isTrue();
        assertThat(view.sessions()).containsExactly(
                new ExceptionPurchaseDetailView.SessionView("Salsa inicial", Instant.parse("2026-11-28T22:00:00Z"),
                        "sábado 28 de noviembre de 2026, 19:00"),
                new ExceptionPurchaseDetailView.SessionView("Sin dato", null, "Sin dato"));
    }

    @Test
    @DisplayName("what the API could not resolve reads 'Sin dato' or 'Sin asignar', and the student is the short id")
    void unresolvedFields() {
        when(adminBillingApiClient.getPurchaseInException(TOKEN, PURCHASE_ID)).thenReturn(new ExceptionPurchaseDetail(
                PURCHASE_ID, "pay-1", USER_ID, null, null, PaymentModality.UNKNOWN, null, null, BigDecimal.TEN, "ARS",
                "OTHER", PaymentStatusType.UNKNOWN, null, " ", Instant.parse("2026-11-21T02:30:00Z"), false,
                List.of()));

        ExceptionPurchaseDetailView view = useCase.execute(TOKEN, PURCHASE_ID);

        assertThat(view.studentLabel()).isEqualTo("5b6f7c8e");
        assertThat(view.studentEmail()).isNull();
        assertThat(view.studentUserId()).isNull();
        assertThat(view.studentLinkable()).isFalse();
        assertThat(view.modalityLabel()).isEqualTo("Sin dato");
        assertThat(view.purchaseType()).isEqualTo("Sin dato");
        assertThat(view.itemLabel()).isEqualTo("Sin dato");
        assertThat(view.methodLabel()).isEqualTo("Sin dato");
        assertThat(view.statusLabel()).isEqualTo("Sin dato");
        assertThat(view.statusChangedAt()).isNull();
        assertThat(view.statusChangedLabel()).isNull();
        assertThat(view.providerLabel()).isEqualTo("Sin asignar");
        assertThat(view.hasProof()).isFalse();
        assertThat(view.hasSessions()).isFalse();
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"INDIVIDUAL, Clase individual", "MERCADO_PAGO, Mercado Pago"})
    @DisplayName("words the individual purchase type and the Mercado Pago method")
    void otherLabels(String value, String label) {
        String type = value.equals("INDIVIDUAL") ? value : "MONTHLY";
        String method = value.equals("MERCADO_PAGO") ? value : "BANK_TRANSFER";
        when(adminBillingApiClient.getPurchaseInException(TOKEN, PURCHASE_ID)).thenReturn(detail("Ana", type, method,
                PaymentStatusType.COMPLETED, null, null, false, List.of()));

        ExceptionPurchaseDetailView view = useCase.execute(TOKEN, PURCHASE_ID);

        assertThat(value.equals("INDIVIDUAL") ? view.purchaseType() : view.methodLabel()).isEqualTo(label);
    }

    @Test
    @DisplayName("a purchase type the BFF does not know reads 'Sin dato'")
    void unknownPurchaseType() {
        when(adminBillingApiClient.getPurchaseInException(TOKEN, PURCHASE_ID)).thenReturn(detail("Ana", "WEEKLY",
                "BANK_TRANSFER", PaymentStatusType.COMPLETED, null, null, false, List.of()));

        assertThat(useCase.execute(TOKEN, PURCHASE_ID).purchaseType()).isEqualTo("Sin dato");
    }

    @Test
    @DisplayName("normalizes the id before asking the API")
    void normalizesTheId() {
        when(adminBillingApiClient.getPurchaseInException(TOKEN, PURCHASE_ID)).thenReturn(detail("Ana", "MONTHLY",
                "BANK_TRANSFER", PaymentStatusType.COMPLETED, null, null, false, List.of()));

        useCase.execute(TOKEN, "  " + PURCHASE_ID.toUpperCase() + " ");

        verify(adminBillingApiClient).getPurchaseInException(TOKEN, PURCHASE_ID);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"not-a-uuid", "../admin", "7a1b2c3d-1d2a-4e3b-9c4d"})
    @DisplayName("an id that is not a UUID is a missing purchase, without calling the API")
    void invalidId(String id) {
        assertThatThrownBy(() -> useCase.execute(TOKEN, id)).isInstanceOfSatisfying(PaymentRefusalException.class,
                e -> assertThat(e.getCode()).isEqualTo(Code.PURCHASE_NOT_FOUND));

        verifyNoInteractions(adminBillingApiClient);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    @DisplayName("a missing access token is unavailable, without calling the API")
    void missingToken(String token) {
        assertThatThrownBy(() -> useCase.execute(token, PURCHASE_ID)).isInstanceOf(ServiceUnavailableException.class);

        verifyNoInteractions(adminBillingApiClient);
    }

    @Test
    @DisplayName("a refusal of the API reaches the caller untouched")
    void propagatesRefusals() {
        PaymentRefusalException refusal = new PaymentRefusalException(Code.PURCHASE_NOT_FOUND);
        when(adminBillingApiClient.getPurchaseInException(TOKEN, PURCHASE_ID)).thenThrow(refusal);

        assertThatThrownBy(() -> useCase.execute(TOKEN, PURCHASE_ID)).isSameAs(refusal);
    }
}
