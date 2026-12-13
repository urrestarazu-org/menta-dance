package com.menta.app.integration.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.menta.app.integration.support.AbstractBillingMySqlIntegrationTest;
import com.menta.auth.application.port.out.AccessTokenIssuer;
import com.menta.auth.application.port.out.ActivationRateLimitPort;
import com.menta.auth.application.port.out.AuthDegradedGuard;
import com.menta.auth.application.port.out.LoginRateLimitPort;
import com.menta.auth.application.port.out.PasswordResetAttemptRateLimitPort;
import com.menta.auth.application.port.out.PasswordResetRequestRateLimitPort;
import com.menta.auth.application.port.out.TokenBlacklistPort;
import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.User;
import com.menta.auth.domain.model.UserId;
import com.menta.auth.domain.model.UserStatus;
import com.menta.auth.domain.repository.UserRepository;
import com.menta.billing.application.port.out.BankTransferRateLimitPort;
import com.menta.billing.application.port.out.BillingPlansRateLimitPort;
import com.menta.billing.application.port.out.CourseCatalogPort;
import com.menta.billing.application.port.out.PaymentPreferencePort;
import com.menta.billing.application.port.out.PaymentProviderPort;
import com.menta.billing.domain.model.Money;
import com.menta.billing.domain.model.Payment;
import com.menta.billing.domain.model.PaymentId;
import com.menta.billing.domain.model.PaymentMethod;
import com.menta.billing.domain.model.PaymentTarget;
import com.menta.billing.domain.model.Purchase;
import com.menta.billing.infrastructure.persistence.mapper.PaymentJpaMapper;
import com.menta.billing.infrastructure.persistence.mapper.PurchaseJpaMapper;
import com.menta.billing.infrastructure.persistence.repository.PaymentJpaRepository;
import com.menta.billing.infrastructure.persistence.repository.PurchaseJpaRepository;
import com.menta.billing.infrastructure.persistence.repository.PurchaseSessionJpaRepository;
import com.menta.physical.application.port.in.ProcessPhysicalCheckInUseCase;
import com.menta.physical.application.port.out.CheckInRateLimitPort;
import com.menta.physical.infrastructure.persistence.entity.PhysicalCourseJpaEntity;
import com.menta.physical.infrastructure.persistence.entity.PhysicalSessionJpaEntity;
import com.menta.physical.infrastructure.persistence.repository.PhysicalCourseJpaRepository;
import com.menta.physical.infrastructure.persistence.repository.PhysicalSessionJpaRepository;
import com.menta.shared.domain.vo.Email;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * End-to-end coverage for the admin EXCEPTION-purchases inbox (#237, design C4, top risk).
 *
 * <p>Mirrors {@link PaymentAdminResolutionIntegrationTest}'s harness (Testcontainers MySQL + real
 * Spring Security filter chain via {@link TestRestTemplate}), but its whole reason to exist is
 * NOT the security assertions — it is proving {@link
 * com.menta.billing.infrastructure.persistence.adapter.PurchaseRepositoryAdapter#findInException}
 * actually runs with {@code Propagation.REQUIRED}, not {@code MANDATORY} (design C4). A
 * controller-unit or adapter-only test would pass under either propagation setting because
 * nothing calls it from within an ambient transaction either way; only a real HTTP round trip
 * through {@code :api:app}'s full Spring context — where the request truly starts with no
 * transaction open — actually exercises the trap.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("integration-test")
class PurchaseAdminExceptionIntegrationTest extends AbstractBillingMySqlIntegrationTest {

    @Autowired private TestRestTemplate http;
    @Autowired private UserRepository userRepository;
    @Autowired private AccessTokenIssuer accessTokenIssuer;
    @Autowired private PaymentJpaRepository paymentRepository;
    @Autowired private PurchaseJpaRepository purchaseRepository;
    @Autowired private PurchaseSessionJpaRepository purchaseSessionRepository;
    @Autowired private PhysicalCourseJpaRepository physicalCourseRepository;
    @Autowired private PhysicalSessionJpaRepository physicalSessionRepository;

    @MockitoBean private PaymentPreferencePort paymentPreferencePort;
    @MockitoBean private PaymentProviderPort paymentProviderPort;
    @MockitoBean private BillingPlansRateLimitPort billingPlansRateLimitPort;
    @MockitoBean private BankTransferRateLimitPort bankTransferRateLimitPort;
    @MockitoBean private CourseCatalogPort courseCatalogPort;
    @MockitoBean private AuthDegradedGuard authDegradedGuard;
    @MockitoBean private TokenBlacklistPort tokenBlacklistPort;
    @MockitoBean private LoginRateLimitPort loginRateLimitPort;
    @MockitoBean private ActivationRateLimitPort activationRateLimitPort;
    @MockitoBean private PasswordResetRequestRateLimitPort passwordResetRequestRateLimitPort;
    @MockitoBean private PasswordResetAttemptRateLimitPort passwordResetAttemptRateLimitPort;
    // ProcessPhysicalCheckInUseCaseImpl needs a RedisTemplate this Redis-less
    // context would otherwise fail to resolve (same rationale as sibling tests).
    @MockitoBean private ProcessPhysicalCheckInUseCase processPhysicalCheckInUseCase;
    // ADR-0044: backed by a RedisTemplate this Redis-less context does not have.
    @MockitoBean private CheckInRateLimitPort checkInRateLimitPort;

    @BeforeEach
    void stubCollaborators() {
        when(tokenBlacklistPort.isBlacklisted(anyString())).thenReturn(false);
        when(tokenBlacklistPort.currentTokenVersion(anyString())).thenReturn(java.util.OptionalLong.empty());
    }

    @AfterEach
    void cleanUp() {
        physicalSessionRepository.deleteAll();
        physicalCourseRepository.deleteAll();
        purchaseSessionRepository.deleteAll();
        purchaseRepository.deleteAll();
        paymentRepository.deleteAll();
    }

    // --- fixtures -----------------------------------------------------------

    private UUID seedAdmin() {
        User user = User.create(
            Email.of("admin-" + UUID.randomUUID() + "@example.com"), "irrelevant-hash", Role.ADMIN,
            java.time.Instant.now()
        );
        userRepository.save(user);
        return user.getId().getValue();
    }

    private HttpHeaders headersFor(UUID userId, Role role) {
        User user = new User(
            UserId.of(userId), Email.of("token-" + UUID.randomUUID() + "@example.com"), "hash", role,
            UserStatus.ACTIVE, Instant.now(), Instant.now()
        );
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(accessTokenIssuer.issue(user).token());
        return headers;
    }

    /** Seeds one purchase already at {@code EXCEPTION}, real-persistence shape (design C1/C4/C7). */
    private void seedExceptionPurchase(UUID ownerId) {
        PaymentId paymentId = PaymentId.generate();
        Payment payment = Payment.awaitingManualVerification(
            paymentId, ownerId, Money.of(new BigDecimal("100.00"), "ARS"), "PHY-EXC-" + paymentId,
            "0000003100000000000000", PaymentMethod.BANK_TRANSFER,
            new PaymentTarget.Physical(UUID.randomUUID().toString()), Instant.now()
        );
        paymentRepository.save(PaymentJpaMapper.toEntity(payment));
        Purchase purchase = Purchase.exception(paymentId, List.of());
        purchaseRepository.save(PurchaseJpaMapper.toEntity(purchase));
    }

    @SuppressWarnings("unchecked")
    private ResponseEntity<Map> listExceptions(HttpHeaders headers) {
        return http.exchange(
            "/api/v1/admin/billing/purchases?status=EXCEPTION", HttpMethod.GET,
            new HttpEntity<>(headers), Map.class
        );
    }

    // --- 3.1: no ambient transaction wraps this HTTP call ---------------------

    /**
     * Proves the {@code REQUIRED} fix (design C4): the fixtures above commit and close their own
     * transactions before this call ever starts — there is NO ambient transaction open when the
     * controller invokes {@code findInException}. Under the {@code MANDATORY} trap this design
     * explicitly rejected, every such call would fail with {@code IllegalTransactionStateException}
     * and surface as a {@code 500}, never a {@code 200}.
     */
    @Test
    void an_admin_lists_exception_purchases_with_no_ambient_transaction_wrapping_the_call() {
        UUID admin = seedAdmin();
        seedExceptionPurchase(admin);

        ResponseEntity<Map> response = listExceptions(headersFor(admin, Role.ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> items = (List<Map<String, Object>>) response.getBody().get("items");
        assertThat(items).isNotEmpty();
    }

    // --- 3.2: anonymous caller -------------------------------------------------

    @Test
    void an_anonymous_caller_is_rejected() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<Map> response = listExceptions(headers);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    // --- #924: the detail of a purchase in exception ----------------------------

    /** Seeds a real buyer, a course with two sessions and an EXCEPTION purchase over them. */
    private UUID seedDetailedExceptionPurchase(UUID buyerId) {
        UUID courseId = UUID.randomUUID();
        physicalCourseRepository.saveAndFlush(new PhysicalCourseJpaEntity(
            courseId, "Salsa inicial", "desc", UUID.randomUUID(), "Ana Perez", "SATURDAY",
            java.time.LocalTime.of(19, 0), 60, "BEGINNER", 20, com.menta.physical.domain.model.CourseStatus.ACTIVE,
            Instant.now(), Instant.now()
        ));
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        physicalSessionRepository.saveAndFlush(new PhysicalSessionJpaEntity(
            first, courseId, Instant.parse("2026-11-20T22:00:00Z"), 20, "SCHEDULED", null));
        physicalSessionRepository.saveAndFlush(new PhysicalSessionJpaEntity(
            second, courseId, Instant.parse("2026-11-27T22:00:00Z"), 20, "SCHEDULED", null));
        PaymentId paymentId = PaymentId.generate();
        paymentRepository.save(PaymentJpaMapper.toEntity(Payment.awaitingManualVerification(
            paymentId, buyerId, Money.of(new BigDecimal("25000.00"), "ARS"), "PHY-DET-" + paymentId,
            "0000003100000000000000", PaymentMethod.BANK_TRANSFER,
            new PaymentTarget.Physical(UUID.randomUUID().toString()), Instant.parse("2026-11-20T10:00:00Z"))));
        Purchase purchase = Purchase.exception(paymentId, List.of(first.toString(), second.toString()));
        purchaseRepository.save(PurchaseJpaMapper.toEntity(purchase));
        purchaseSessionRepository.saveAll(PurchaseJpaMapper.toSessionEntities(purchase));
        return purchase.getId();
    }

    @SuppressWarnings("unchecked")
    private ResponseEntity<Map> detail(Object purchaseId, HttpHeaders headers) {
        return http.exchange("/api/v1/admin/billing/purchases/" + purchaseId, HttpMethod.GET,
            new HttpEntity<>(headers), Map.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void an_admin_reads_the_detail_with_the_buyer_and_the_affected_classes() {
        UUID admin = seedAdmin();
        UUID purchaseId = seedDetailedExceptionPurchase(admin);

        ResponseEntity<Map> response = detail(purchaseId, headersFor(admin, Role.ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> body = response.getBody();
        assertThat(body.get("purchaseId")).isEqualTo(purchaseId.toString());
        assertThat(body.get("userId")).isEqualTo(admin.toString());
        assertThat(body.get("buyerEmail")).asString().startsWith("admin-");
        assertThat(body.get("buyerName")).isEqualTo(body.get("buyerEmail"));
        assertThat(body.get("targetModality")).isEqualTo("PHYSICAL");
        assertThat(body.get("paymentMethod")).isEqualTo("BANK_TRANSFER");
        assertThat(body.get("paymentStatus")).isEqualTo("AWAITING_MANUAL_VERIFICATION");
        assertThat(body.get("hasProof")).isEqualTo(false);
        assertThat(new BigDecimal(body.get("amount").toString())).isEqualByComparingTo("25000.00");
        List<Map<String, Object>> sessions = (List<Map<String, Object>>) body.get("sessions");
        assertThat(sessions).extracting(session -> session.get("courseName"))
            .containsExactly("Salsa inicial", "Salsa inicial");
        assertThat(sessions).extracting(session -> session.get("scheduledAt"))
            .containsExactly("2026-11-20T22:00:00Z", "2026-11-27T22:00:00Z");
        assertThat(body).doesNotContainKeys("expectedMerchantAccountId", "expectedExternalReference");
    }

    @Test
    void the_list_names_each_buyer() {
        UUID admin = seedAdmin();
        seedDetailedExceptionPurchase(admin);

        ResponseEntity<Map> response = listExceptions(headersFor(admin, Role.ADMIN));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) response.getBody().get("items");
        assertThat(items).singleElement().satisfies(item ->
            assertThat(item.get("buyerEmail")).asString().startsWith("admin-"));
    }

    @Test
    void the_detail_of_a_purchase_that_is_no_longer_in_exception_is_not_found() {
        UUID admin = seedAdmin();
        PaymentId paymentId = PaymentId.generate();
        paymentRepository.save(PaymentJpaMapper.toEntity(Payment.awaitingManualVerification(
            paymentId, admin, Money.of(new BigDecimal("10.00"), "ARS"), "PHY-ASG-" + paymentId,
            "0000003100000000000000", PaymentMethod.BANK_TRANSFER,
            new PaymentTarget.Physical(UUID.randomUUID().toString()), Instant.now())));
        Purchase assigned = new Purchase(UUID.randomUUID(), paymentId, List.of("s-1"),
            com.menta.billing.domain.model.FulfillmentStatus.ASSIGNED);
        purchaseRepository.save(PurchaseJpaMapper.toEntity(assigned));

        assertThat(detail(assigned.getId(), headersFor(admin, Role.ADMIN)).getStatusCode())
            .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(detail(UUID.randomUUID(), headersFor(admin, Role.ADMIN)).getStatusCode())
            .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void the_detail_is_for_admins_only() {
        UUID admin = seedAdmin();
        UUID purchaseId = seedDetailedExceptionPurchase(admin);

        assertThat(detail(purchaseId, headersFor(UUID.randomUUID(), Role.STUDENT)).getStatusCode())
            .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(detail(purchaseId, headersFor(UUID.randomUUID(), Role.INSTRUCTOR)).getStatusCode())
            .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(detail(purchaseId, new HttpHeaders()).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void a_detail_id_that_is_not_a_uuid_is_a_bad_request() {
        assertThat(detail("not-a-uuid", headersFor(seedAdmin(), Role.ADMIN)).getStatusCode())
            .isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
