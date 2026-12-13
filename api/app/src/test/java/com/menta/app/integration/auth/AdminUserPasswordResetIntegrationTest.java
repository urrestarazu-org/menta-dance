package com.menta.app.integration.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.menta.app.outbox.OutboxBlacklistReconciler;
import com.menta.auth.application.port.out.PasswordResetAttemptRateLimitPort;
import com.menta.auth.application.port.out.RateLimitDecision;
import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.User;
import com.menta.auth.domain.model.UserId;
import com.menta.auth.domain.model.UserStatus;
import com.menta.auth.infrastructure.persistence.entity.ActivationTokenJpaEntity;
import com.menta.auth.infrastructure.persistence.entity.OutboxRowJpaEntity;
import com.menta.auth.infrastructure.persistence.entity.PasswordResetTokenJpaEntity;
import com.menta.auth.infrastructure.persistence.entity.UserAuditJpaEntity;
import com.menta.auth.infrastructure.persistence.repository.ActivationTokenJpaRepository;
import com.menta.auth.infrastructure.persistence.repository.PasswordResetTokenJpaRepository;
import com.menta.auth.infrastructure.persistence.repository.UserAuditJpaRepository;
import com.menta.shared.domain.vo.Email;
import com.menta.shared.outbox.OutboxStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * End-to-end coverage of {@code POST /api/v1/admin/users/{userId}/password-reset} (#911) against real MySQL: the
 * single-use link really lets the user choose a new password through the public reset (or activation) endpoint, a
 * completed reset closes the user's sessions, the email delivery queues the usual outbox event, the link delivery
 * leaves no recoverable copy of the token, and every issue is audited without the token.
 */
@ExtendWith(OutputCaptureExtension.class)
class AdminUserPasswordResetIntegrationTest extends AbstractAdminUserIntegrationTest {

    private static final String NEW_PASSWORD = "Brand9NewPassword";

    @Autowired private TestRestTemplate http;
    @Autowired private UserAuditJpaRepository auditRepository;
    @Autowired private PasswordResetTokenJpaRepository passwordResetTokenRepository;
    @Autowired private ActivationTokenJpaRepository activationTokenRepository;
    @Autowired private PasswordResetAttemptRateLimitPort passwordResetAttemptRateLimitPort;
    @Autowired private OutboxBlacklistReconciler reconciler;

    @BeforeEach
    void allowResetAttempts() {
        when(passwordResetAttemptRateLimitPort.consume(anyString())).thenReturn(RateLimitDecision.allowed());
    }

    private static HttpHeaders json() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private ResponseEntity<Map> login(String email, String password) {
        return http.exchange("/api/v1/auth/login", HttpMethod.POST,
            new HttpEntity<>(Map.of("email", email, "password", password), json()), Map.class);
    }

    private String adminToken() {
        User admin = newUser(Role.ADMIN);
        return (String) login(admin.getEmail().getValue(), RAW_PASSWORD).getBody().get("access_token");
    }

    private ResponseEntity<Map> issue(String accessToken, UserId userId, String delivery) {
        HttpHeaders headers = json();
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return http.exchange("/api/v1/admin/users/" + userId.getValue() + "/password-reset", HttpMethod.POST,
            new HttpEntity<>(Map.of("delivery", delivery), headers), Map.class);
    }

    private ResponseEntity<Map> post(String url, Map<String, Object> body) {
        return http.exchange(url, HttpMethod.POST, new HttpEntity<>(body, json()), Map.class);
    }

    private static String tokenOf(String link) {
        return link.substring(link.lastIndexOf('/') + 1);
    }

    private List<OutboxRowJpaEntity> events(String type) {
        return outboxRowJpaRepository.findAll().stream().filter(row -> type.equals(row.getEventType())).toList();
    }

    @Test
    void a_link_lets_the_user_choose_a_new_password_once_and_closes_every_session(CapturedOutput output) {
        final String adminToken = adminToken();
        final User student = newUser(Role.STUDENT);
        final String email = student.getEmail().getValue();
        final ResponseEntity<Map> session = login(email, RAW_PASSWORD);
        final String oldRefresh = session.getHeaders().getFirst("X-Refresh-Token");
        final Instant before = Instant.now();

        ResponseEntity<Map> response = issue(adminToken, student.getId(), "LINK");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody()).containsEntry("delivery", "LINK").containsEntry("kind", "PASSWORD_RESET");
        String link = (String) response.getBody().get("link");
        assertThat(link).startsWith("http://localhost:8080/restablecer-contrasena/");
        Instant expiresAt = Instant.parse((String) response.getBody().get("expiresAt"));
        assertThat(Duration.between(before, expiresAt)).isBetween(Duration.ofMinutes(59), Duration.ofMinutes(61));

        // Only the hash is stored: nothing in the database can give the raw token back, and nothing is queued.
        PasswordResetTokenJpaEntity stored = passwordResetTokenRepository.findAll().stream()
            .filter(token -> token.getUserId().equals(student.getId().getValue())).findFirst().orElseThrow();
        assertThat(stored.getDeliveryCiphertext()).isNull();
        assertThat(stored.getDeliveryNonce()).isNull();
        assertThat(stored.getDeliveryKeyVersion()).isNull();
        assertThat(stored.getTokenHash()).isNotEqualTo(tokenOf(link));
        assertThat(events("auth.PasswordResetRequested")).isEmpty();

        List<UserAuditJpaEntity> audit = auditRepository.findByUserIdOrderByCreatedAtAsc(student.getId().getValue());
        assertThat(audit).hasSize(1);
        assertThat(audit.get(0).getAction()).isEqualTo("PASSWORD_RESET_ISSUED");
        assertThat(audit.get(0).getNewValue()).isEqualTo("LINK:PASSWORD_RESET");
        assertThat(audit.get(0).getPreviousValue()).isNull();
        assertThat(audit.get(0).getActorId()).isNotEqualTo(student.getId().getValue());

        ResponseEntity<Map> reset = post("/api/v1/auth/reset-password",
            Map.of("token", tokenOf(link), "newPassword", NEW_PASSWORD));
        assertThat(reset.getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(login(email, NEW_PASSWORD).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login(email, RAW_PASSWORD).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        HttpHeaders refreshHeaders = new HttpHeaders();
        refreshHeaders.set("X-Refresh-Token", oldRefresh);
        assertThat(http.exchange("/api/v1/auth/refresh", HttpMethod.POST, new HttpEntity<>(refreshHeaders), Map.class)
            .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        // Single use: the same link cannot be used again.
        assertThat(post("/api/v1/auth/reset-password",
            Map.of("token", tokenOf(link), "newPassword", "Another7Password")).getStatusCode())
            .isNotEqualTo(HttpStatus.OK);
        assertThat(output.getAll()).doesNotContain(tokenOf(link));
    }

    @Test
    void the_same_user_can_complete_two_resets_in_a_row_and_each_one_is_projected() {
        // #915: both completions used to share aggregate_id = userId, so the second one broke the outbox unique key.
        final String adminToken = adminToken();
        final User student = newUser(Role.STUDENT);
        final String studentId = student.getId().getValue().toString();
        final long versionBefore = userRepository.findById(student.getId()).orElseThrow().getTokenVersion();

        String firstToken = tokenOf((String) issue(adminToken, student.getId(), "LINK").getBody().get("link"));
        ResponseEntity<Map> firstReset = post("/api/v1/auth/reset-password",
            Map.of("token", firstToken, "newPassword", NEW_PASSWORD));
        String secondToken = tokenOf((String) issue(adminToken, student.getId(), "LINK").getBody().get("link"));
        ResponseEntity<Map> secondReset = post("/api/v1/auth/reset-password",
            Map.of("token", secondToken, "newPassword", "Second8NewPassword"));

        assertThat(firstReset.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secondReset.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login(student.getEmail().getValue(), "Second8NewPassword").getStatusCode())
            .isEqualTo(HttpStatus.OK);
        assertThat(userRepository.findById(student.getId()).orElseThrow().getTokenVersion())
            .isEqualTo(versionBefore + 2);

        reconciler.processBatch();
        List<OutboxRowJpaEntity> completed = events("auth.PasswordResetCompleted");
        assertThat(completed).hasSize(2)
            .allSatisfy(row -> assertThat(row.getStatus()).isEqualTo(OutboxStatus.COMPLETED))
            .allSatisfy(row -> assertThat(row.getPayload()).contains(studentId));
        assertThat(completed).extracting(OutboxRowJpaEntity::getAggregateId).doesNotHaveDuplicates();
        // Only the second event carries versionBefore + 2, so this proves it was consumed too.
        assertThat(projectedVersions).containsEntry(studentId, versionBefore + 2);
    }

    @Test
    void a_new_link_supersedes_the_previous_one() {
        final String adminToken = adminToken();
        final User student = newUser(Role.STUDENT);

        String first = tokenOf((String) issue(adminToken, student.getId(), "LINK").getBody().get("link"));
        String second = tokenOf((String) issue(adminToken, student.getId(), "LINK").getBody().get("link"));

        assertThat(post("/api/v1/auth/reset-password", Map.of("token", first, "newPassword", NEW_PASSWORD))
            .getStatusCode()).isEqualTo(HttpStatus.GONE);
        assertThat(post("/api/v1/auth/reset-password", Map.of("token", second, "newPassword", NEW_PASSWORD))
            .getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void email_queues_the_usual_reset_email_and_returns_no_link() {
        final String adminToken = adminToken();
        final User student = newUser(Role.STUDENT);

        ResponseEntity<Map> response = issue(adminToken, student.getId(), "EMAIL");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody()).containsEntry("delivery", "EMAIL").containsEntry("kind", "PASSWORD_RESET")
            .containsEntry("link", null);
        List<OutboxRowJpaEntity> queued = events("auth.PasswordResetRequested");
        assertThat(queued).hasSize(1);
        PasswordResetTokenJpaEntity stored = passwordResetTokenRepository.findAll().stream()
            .filter(token -> token.getUserId().equals(student.getId().getValue())).findFirst().orElseThrow();
        assertThat(queued.get(0).getPayload()).contains(stored.getId().toString());
        assertThat(auditRepository.findByUserIdOrderByCreatedAtAsc(student.getId().getValue()))
            .extracting(UserAuditJpaEntity::getNewValue).containsExactly("EMAIL:PASSWORD_RESET");
    }

    @Test
    void a_pending_account_gets_an_activation_link_that_activates_it_with_the_chosen_password() {
        final String adminToken = adminToken();
        final String staffEmail = "pendiente-" + System.nanoTime() + "@example.com";
        HttpHeaders headers = json();
        headers.setBearerAuth(adminToken);
        assertThat(http.exchange("/api/v1/admin/users", HttpMethod.POST, new HttpEntity<>(Map.of("email", staffEmail,
            "firstName", "Ada", "lastName", "Lovelace", "role", "RECEPTIONIST"), headers), Map.class)
            .getStatusCode()).isEqualTo(HttpStatus.CREATED);
        User pending = userRepository.findByEmail(Email.of(staffEmail)).orElseThrow();
        final int activationEmailsBefore = events("auth.AccountActivationRequested").size();

        ResponseEntity<Map> response = issue(adminToken, pending.getId(), "LINK");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("kind", "ACTIVATION");
        String link = (String) response.getBody().get("link");
        assertThat(link).startsWith("http://localhost:8080/activar/");
        assertThat(events("auth.AccountActivationRequested")).hasSize(activationEmailsBefore);
        // The activation token the creation emailed is superseded; the new one keeps no envelope.
        List<ActivationTokenJpaEntity> tokens = activationTokenRepository.findAll().stream()
            .filter(token -> token.getUserId().equals(pending.getId().getValue())).toList();
        assertThat(tokens).hasSize(2);
        assertThat(tokens).filteredOn(token -> token.getInvalidatedAt() == null).singleElement()
            .satisfies(live -> assertThat(live.getDeliveryCiphertext()).isNull());

        ResponseEntity<Void> activated = http.exchange("/api/v1/auth/activate", HttpMethod.POST,
            new HttpEntity<>(Map.of("token", tokenOf(link), "password", NEW_PASSWORD), json()), Void.class);
        assertThat(activated.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(userRepository.findById(pending.getId()).orElseThrow().getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(login(staffEmail, NEW_PASSWORD).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void a_frozen_account_is_refused_with_nothing_issued_or_audited() {
        final String adminToken = adminToken();
        User student = newUser(Role.STUDENT);
        student.deactivate(Instant.now());
        userRepository.save(student);

        ResponseEntity<Map> response = issue(adminToken, student.getId(), "LINK");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).containsEntry("code", "USER_NOT_ELIGIBLE_FOR_PASSWORD_RESET");
        assertThat(passwordResetTokenRepository.findAll()).isEmpty();
        assertThat(auditRepository.findByUserIdOrderByCreatedAtAsc(student.getId().getValue())).isEmpty();
    }

    @Test
    void only_an_admin_may_issue_it_and_an_unknown_user_is_404() {
        User instructor = newUser(Role.INSTRUCTOR);
        String instructorToken = (String) login(instructor.getEmail().getValue(), RAW_PASSWORD).getBody()
            .get("access_token");

        assertThat(issue(instructorToken, instructor.getId(), "LINK").getStatusCode())
            .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(issue(null, instructor.getId(), "LINK").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        ResponseEntity<Map> unknown = issue(adminToken(), UserId.generate(), "EMAIL");
        assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(unknown.getBody()).containsEntry("code", "USER_NOT_FOUND");
        assertThat(passwordResetTokenRepository.findAll()).isEmpty();
    }
}
