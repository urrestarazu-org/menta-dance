package com.menta.billing.application.usecase;

import com.menta.billing.application.dto.ExceptionPurchaseDetail;
import com.menta.billing.application.dto.ExceptionPurchaseDetail.AffectedSession;
import com.menta.billing.application.dto.PhysicalSessionInfo;
import com.menta.billing.application.port.in.GetExceptionPurchaseUseCase;
import com.menta.billing.application.port.out.CourseCatalogPort;
import com.menta.billing.application.port.out.PaymentProofRepository;
import com.menta.billing.application.port.out.PaymentRepository;
import com.menta.billing.application.port.out.PhysicalCourseQuoteRepository;
import com.menta.billing.application.port.out.PhysicalSessionLookupPort;
import com.menta.billing.application.port.out.PlanRepository;
import com.menta.billing.application.port.out.PurchaseRepository;
import com.menta.billing.domain.exception.PurchaseNotFoundException;
import com.menta.billing.domain.model.Payment;
import com.menta.billing.domain.model.PaymentTarget;
import com.menta.billing.domain.model.PhysicalCourseQuote;
import com.menta.billing.domain.model.PlanId;
import com.menta.billing.domain.model.Purchase;
import com.menta.shared.auth.UserIdentity;
import com.menta.shared.auth.UserIdentityPort;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;

/**
 * Assembles the read-only detail of a purchase in {@code EXCEPTION} (#924). Each lookup is one query or one
 * batch whatever the number of classes: the purchase, its payment, the quote or plan it funds, the course title,
 * the classes, the buyer and whether a proof exists. Whatever the other modules cannot answer is left {@code null}
 * instead of failing the detail.
 *
 * <p>Not transactional on purpose: {@link CourseCatalogPort} degrades a failing module by catching its exception,
 * which an enclosing transaction would turn rollback-only. Every repository read opens its own read-only one.</p>
 */
@RequiredArgsConstructor
public class GetExceptionPurchaseUseCaseImpl implements GetExceptionPurchaseUseCase {

    private final PurchaseRepository purchaseRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentProofRepository paymentProofRepository;
    private final PhysicalCourseQuoteRepository quoteRepository;
    private final PlanRepository planRepository;
    private final CourseCatalogPort courseCatalogPort;
    private final PhysicalSessionLookupPort sessionLookupPort;
    private final UserIdentityPort userIdentityPort;

    @Override
    public ExceptionPurchaseDetail get(UUID purchaseId) {
        Purchase purchase = purchaseRepository.findExceptionById(purchaseId)
            .orElseThrow(() -> new PurchaseNotFoundException(purchaseId));
        Payment payment = paymentRepository.findById(purchase.getPaymentId())
            .orElseThrow(() -> new PurchaseNotFoundException(purchaseId));
        Optional<UserIdentity> buyer = Optional.ofNullable(
            userIdentityPort.identitiesOf(List.of(payment.getUserId())).get(payment.getUserId()));
        Item item = item(payment.getTarget());
        return new ExceptionPurchaseDetail(
            purchase.getId(), payment.getId().getValue(), payment.getUserId(),
            buyer.map(UserIdentity::displayName).orElse(null), buyer.map(UserIdentity::email).orElse(null),
            item.modality(), item.reference(), item.purchaseType(), item.courseId(), item.name(),
            payment.getExpectedAmount().getAmount(), payment.getExpectedAmount().getCurrency(),
            payment.getPaymentMethod().name(), PaymentStatusNames.of(payment.getStatus()),
            payment.statusChangedAt().orElse(null), payment.getProviderPaymentId().orElse(null),
            payment.getCreatedAt(), paymentProofRepository.findByPaymentId(payment.getId()).isPresent(),
            sessions(purchase.getPhysicalSessionIds())
        );
    }

    private Item item(PaymentTarget target) {
        return switch (target) {
            case PaymentTarget.Physical physical -> physicalItem(physical);
            case PaymentTarget.Virtual virtual -> new Item("VIRTUAL", virtual.planId(), null, null,
                planRepository.findById(PlanId.of(virtual.planId())).map(plan -> plan.getName()).orElse(null));
        };
    }

    private Item physicalItem(PaymentTarget.Physical physical) {
        Optional<PhysicalCourseQuote> quote = quoteRepository.findById(physical.quoteId());
        String courseId = quote.map(PhysicalCourseQuote::getCourseId).orElse(null);
        String courseTitle = courseId == null ? null : courseCatalogPort.courseNames(List.of(courseId)).get(courseId);
        return new Item("PHYSICAL", physical.quoteId(), quote.map(found -> found.getPurchaseType().name()).orElse(null),
            courseId, courseTitle);
    }

    private List<AffectedSession> sessions(List<String> sessionIds) {
        if (sessionIds.isEmpty()) {
            return List.of();
        }
        Map<String, PhysicalSessionInfo> infos = sessionLookupPort.findSessions(sessionIds);
        return sessionIds.stream().map(id -> {
            PhysicalSessionInfo info = infos.get(id);
            return info == null
                ? new AffectedSession(id, null, null, null)
                : new AffectedSession(id, info.courseId(), info.courseTitle(), info.scheduledAt());
        }).toList();
    }

    private record Item(String modality, String reference, String purchaseType, String courseId, String name) {
    }
}
