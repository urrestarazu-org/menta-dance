package com.menta.billing.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.billing.application.dto.ExceptionPurchaseDetail;
import com.menta.billing.application.dto.PhysicalSessionInfo;
import com.menta.billing.application.port.out.CourseCatalogPort;
import com.menta.billing.application.port.out.PaymentProofRepository;
import com.menta.billing.application.port.out.PaymentRepository;
import com.menta.billing.application.port.out.PhysicalCourseQuoteRepository;
import com.menta.billing.application.port.out.PhysicalSessionLookupPort;
import com.menta.billing.application.port.out.PlanRepository;
import com.menta.billing.application.port.out.PurchaseRepository;
import com.menta.billing.domain.exception.PurchaseNotFoundException;
import com.menta.billing.domain.model.FulfillmentStatus;
import com.menta.billing.domain.model.Money;
import com.menta.billing.domain.model.Payment;
import com.menta.billing.domain.model.PaymentId;
import com.menta.billing.domain.model.PaymentMethod;
import com.menta.billing.domain.model.PaymentProof;
import com.menta.billing.domain.model.PaymentStatus;
import com.menta.billing.domain.model.PaymentTarget;
import com.menta.billing.domain.model.PhysicalCourseQuote;
import com.menta.billing.domain.model.Plan;
import com.menta.billing.domain.model.PlanId;
import com.menta.billing.domain.model.PlanStatus;
import com.menta.billing.domain.model.Purchase;
import com.menta.billing.domain.model.PurchaseType;
import com.menta.billing.domain.model.QuoteAvailability;
import com.menta.shared.auth.UserIdentity;
import com.menta.shared.auth.UserIdentityPort;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The detail of a purchase in exception (#924): everything an administrator needs to decide, read in batches. */
class GetExceptionPurchaseUseCaseImplTest {

    private static final Instant CREATED_AT = Instant.parse("2026-11-20T23:30:00Z");
    private static final UUID PURCHASE_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID COURSE_ID = UUID.randomUUID();
    private static final PaymentId PAYMENT_ID = PaymentId.generate();
    private static final UUID QUOTE_ID = UUID.randomUUID();

    private final PurchaseRepository purchaseRepository = mock(PurchaseRepository.class);
    private final PaymentRepository paymentRepository = mock(PaymentRepository.class);
    private final PaymentProofRepository proofRepository = mock(PaymentProofRepository.class);
    private final PhysicalCourseQuoteRepository quoteRepository = mock(PhysicalCourseQuoteRepository.class);
    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final CourseCatalogPort courseCatalog = mock(CourseCatalogPort.class);
    private final PhysicalSessionLookupPort sessionLookup = mock(PhysicalSessionLookupPort.class);
    private final UserIdentityPort userIdentity = mock(UserIdentityPort.class);
    private GetExceptionPurchaseUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new GetExceptionPurchaseUseCaseImpl(purchaseRepository, paymentRepository, proofRepository,
            quoteRepository, planRepository, courseCatalog, sessionLookup, userIdentity);
    }

    private static Payment payment(
        PaymentTarget target, PaymentMethod method, PaymentStatus status, String providerId
    ) {
        return new Payment(PAYMENT_ID, USER_ID, providerId, Money.of(new BigDecimal("25000.00"), "ARS"), "ext-1",
            "merchant-1", method, target, status, CREATED_AT);
    }

    private static Purchase purchase(List<String> sessionIds) {
        return new Purchase(PURCHASE_ID, PAYMENT_ID, sessionIds, FulfillmentStatus.EXCEPTION);
    }

    private static PhysicalCourseQuote quote(PurchaseType type) {
        return PhysicalCourseQuote.reconstitute(QUOTE_ID, COURSE_ID.toString(), type,
            Money.of(new BigDecimal("25000.00"), "ARS"), BigDecimal.TEN, 1, 4,
            type == PurchaseType.INDIVIDUAL ? "session-1" : null, Money.of(new BigDecimal("25000.00"), "ARS"),
            QuoteAvailability.AVAILABLE, CREATED_AT, CREATED_AT.plusSeconds(3600));
    }

    @Test
    void a_physical_purchase_carries_the_buyer_the_course_the_payment_and_every_affected_class() {
        when(purchaseRepository.findExceptionById(PURCHASE_ID))
            .thenReturn(Optional.of(purchase(List.of("s-1", "s-2"))));
        when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.of(payment(
            new PaymentTarget.Physical(QUOTE_ID.toString()), PaymentMethod.BANK_TRANSFER,
            new PaymentStatus.Completed(CREATED_AT.plusSeconds(60)), "prov-9")));
        when(quoteRepository.findById(QUOTE_ID.toString())).thenReturn(Optional.of(quote(PurchaseType.MONTHLY)));
        when(courseCatalog.courseNames(any())).thenReturn(Map.of(COURSE_ID.toString(), "Salsa inicial"));
        when(proofRepository.findByPaymentId(PAYMENT_ID)).thenReturn(Optional.of(mock(PaymentProof.class)));
        when(userIdentity.identitiesOf(any()))
            .thenReturn(Map.of(USER_ID, new UserIdentity("Ana Perez", "ana@example.com")));
        when(sessionLookup.findSessions(any())).thenReturn(Map.of(
            "s-2", new PhysicalSessionInfo(
                "s-2", COURSE_ID.toString(), "Salsa inicial", Instant.parse("2026-11-27T22:00:00Z")),
            "s-1", new PhysicalSessionInfo(
                "s-1", COURSE_ID.toString(), "Salsa inicial", Instant.parse("2026-11-20T22:00:00Z"))));

        ExceptionPurchaseDetail detail = useCase.get(PURCHASE_ID);

        assertThat(detail.purchaseId()).isEqualTo(PURCHASE_ID);
        assertThat(detail.paymentId()).isEqualTo(PAYMENT_ID.getValue());
        assertThat(detail.userId()).isEqualTo(USER_ID);
        assertThat(detail.buyerName()).isEqualTo("Ana Perez");
        assertThat(detail.buyerEmail()).isEqualTo("ana@example.com");
        assertThat(detail.targetModality()).isEqualTo("PHYSICAL");
        assertThat(detail.purchaseType()).isEqualTo("MONTHLY");
        assertThat(detail.courseId()).isEqualTo(COURSE_ID.toString());
        assertThat(detail.itemName()).isEqualTo("Salsa inicial");
        assertThat(detail.amount()).isEqualByComparingTo("25000.00");
        assertThat(detail.currency()).isEqualTo("ARS");
        assertThat(detail.paymentMethod()).isEqualTo("BANK_TRANSFER");
        assertThat(detail.paymentStatus()).isEqualTo("COMPLETED");
        assertThat(detail.paymentStatusChangedAt()).isEqualTo(CREATED_AT.plusSeconds(60));
        assertThat(detail.providerPaymentId()).isEqualTo("prov-9");
        assertThat(detail.createdAt()).isEqualTo(CREATED_AT);
        assertThat(detail.hasProof()).isTrue();
        assertThat(detail.sessions()).extracting(ExceptionPurchaseDetail.AffectedSession::sessionId)
            .containsExactly("s-1", "s-2");
        assertThat(detail.sessions().get(0).courseName()).isEqualTo("Salsa inicial");
        assertThat(detail.sessions().get(0).scheduledAt()).isEqualTo(Instant.parse("2026-11-20T22:00:00Z"));
    }

    @Test
    void every_lookup_is_one_batch_whatever_the_number_of_classes() {
        when(purchaseRepository.findExceptionById(PURCHASE_ID))
            .thenReturn(Optional.of(purchase(List.of("s-1", "s-2", "s-3"))));
        when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.of(payment(
            new PaymentTarget.Physical(QUOTE_ID.toString()), PaymentMethod.MERCADO_PAGO,
            new PaymentStatus.Completed(CREATED_AT), null)));
        when(quoteRepository.findById(any())).thenReturn(Optional.of(quote(PurchaseType.MONTHLY)));
        when(courseCatalog.courseNames(any())).thenReturn(Map.of());
        when(proofRepository.findByPaymentId(any())).thenReturn(Optional.empty());
        when(userIdentity.identitiesOf(any())).thenReturn(Map.of());
        when(sessionLookup.findSessions(any())).thenReturn(Map.of());

        useCase.get(PURCHASE_ID);

        ArgumentCaptor<Collection<String>> sessions = ArgumentCaptor.forClass(Collection.class);
        verify(sessionLookup).findSessions(sessions.capture());
        assertThat(sessions.getValue()).containsExactly("s-1", "s-2", "s-3");
        verify(courseCatalog).courseNames(List.of(COURSE_ID.toString()));
        verify(userIdentity).identitiesOf(List.of(USER_ID));
    }

    @Test
    void whatever_cannot_be_resolved_is_absent_instead_of_failing_the_detail() {
        when(purchaseRepository.findExceptionById(PURCHASE_ID)).thenReturn(Optional.of(purchase(List.of("s-1"))));
        when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.of(payment(
            new PaymentTarget.Physical(QUOTE_ID.toString()), PaymentMethod.MERCADO_PAGO,
            new PaymentStatus.ReconciliationRequired("mismatch"), null)));
        when(quoteRepository.findById(any())).thenReturn(Optional.empty());
        when(proofRepository.findByPaymentId(any())).thenReturn(Optional.empty());
        when(userIdentity.identitiesOf(any())).thenReturn(Map.of());
        when(sessionLookup.findSessions(any())).thenReturn(Map.of());

        ExceptionPurchaseDetail detail = useCase.get(PURCHASE_ID);

        assertThat(detail.buyerName()).isNull();
        assertThat(detail.buyerEmail()).isNull();
        assertThat(detail.purchaseType()).isNull();
        assertThat(detail.courseId()).isNull();
        assertThat(detail.itemName()).isNull();
        assertThat(detail.paymentStatus()).isEqualTo("RECONCILIATION_REQUIRED");
        assertThat(detail.paymentStatusChangedAt()).isNull();
        assertThat(detail.hasProof()).isFalse();
        assertThat(detail.sessions()).singleElement().satisfies(session -> {
            assertThat(session.sessionId()).isEqualTo("s-1");
            assertThat(session.courseId()).isNull();
            assertThat(session.courseName()).isNull();
            assertThat(session.scheduledAt()).isNull();
        });
        verifyNoInteractions(courseCatalog, planRepository);
    }

    @Test
    void a_purchase_that_never_had_a_class_asks_for_no_classes() {
        when(purchaseRepository.findExceptionById(PURCHASE_ID)).thenReturn(Optional.of(purchase(List.of())));
        when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.of(payment(
            new PaymentTarget.Physical(QUOTE_ID.toString()), PaymentMethod.MERCADO_PAGO,
            new PaymentStatus.AwaitingProvider(), null)));
        when(quoteRepository.findById(any())).thenReturn(Optional.of(quote(PurchaseType.INDIVIDUAL)));
        when(courseCatalog.courseNames(any())).thenReturn(Map.of(COURSE_ID.toString(), "Salsa inicial"));
        when(proofRepository.findByPaymentId(any())).thenReturn(Optional.empty());
        when(userIdentity.identitiesOf(any())).thenReturn(Map.of());

        ExceptionPurchaseDetail detail = useCase.get(PURCHASE_ID);

        assertThat(detail.sessions()).isEmpty();
        assertThat(detail.purchaseType()).isEqualTo("INDIVIDUAL");
        verify(sessionLookup, never()).findSessions(any());
    }

    @Test
    void a_virtual_payment_names_its_plan() {
        PlanId planId = PlanId.generate();
        when(purchaseRepository.findExceptionById(PURCHASE_ID)).thenReturn(Optional.of(purchase(List.of())));
        when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.of(payment(
            new PaymentTarget.Virtual(planId.toString()), PaymentMethod.MERCADO_PAGO,
            new PaymentStatus.Completed(CREATED_AT), null)));
        when(planRepository.findById(planId)).thenReturn(Optional.of(new Plan(planId, "Plan Mensual", "desc",
            Money.of(BigDecimal.TEN, "ARS"), 30, false, PlanStatus.ACTIVE, "t", "c", List.of(),
            Set.of(PaymentMethod.MERCADO_PAGO))));
        when(proofRepository.findByPaymentId(any())).thenReturn(Optional.empty());
        when(userIdentity.identitiesOf(any())).thenReturn(Map.of());

        ExceptionPurchaseDetail detail = useCase.get(PURCHASE_ID);

        assertThat(detail.targetModality()).isEqualTo("VIRTUAL");
        assertThat(detail.itemName()).isEqualTo("Plan Mensual");
        assertThat(detail.courseId()).isNull();
        verifyNoInteractions(quoteRepository, courseCatalog);
    }

    @Test
    void a_purchase_that_is_not_in_exception_is_not_found() {
        when(purchaseRepository.findExceptionById(PURCHASE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.get(PURCHASE_ID)).isInstanceOf(PurchaseNotFoundException.class);
        verifyNoInteractions(paymentRepository, userIdentity, sessionLookup);
    }

    @Test
    void a_purchase_whose_payment_is_missing_is_not_found() {
        when(purchaseRepository.findExceptionById(PURCHASE_ID)).thenReturn(Optional.of(purchase(List.of())));
        when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.get(PURCHASE_ID)).isInstanceOf(PurchaseNotFoundException.class);
    }
}
