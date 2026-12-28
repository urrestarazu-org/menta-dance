package com.menta.app.integration.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.menta.auth.application.port.out.PasswordResetAttemptRateLimitPort;
import com.menta.auth.application.port.out.RateLimitDecision;
import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.User;
import com.menta.auth.domain.model.UserId;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * End-to-end coverage of {@code GET /api/v1/admin/users/{userId}} (#911) against real MySQL: the account fields,
 * the history newest first with the actors named by email (or {@code null} once the actor's account is gone), the
 * {@code PASSWORD_RESET_ISSUED} row after issuing a link, and nothing secret in the answer.
 */
class AdminUserDetailIntegrationTest extends AbstractAdminUserIntegrationTest {

    @Autowired private TestRestTemplate http;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordResetAttemptRateLimitPort passwordResetAttemptRateLimitPort;
    @LocalServerPort private int port;

    @BeforeEach
    void allowResetAttempts() {
        when(passwordResetAttemptRateLimitPort.consume(anyString())).thenReturn(RateLimitDecision.allowed());
    }

    private static HttpHeaders json() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private String tokenOf(User user) {
        return (String) http.exchange("/api/v1/auth/login", HttpMethod.POST, new HttpEntity<>(
            Map.of("email", user.getEmail().getValue(), "password", RAW_PASSWORD), json()), Map.class)
            .getBody().get("access_token");
    }

    private ResponseEntity<String> detail(String accessToken, String userId) {
        HttpHeaders headers = new HttpHeaders();
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return http.exchange("/api/v1/admin/users/" + userId, HttpMethod.GET, new HttpEntity<>(headers),
            String.class);
    }

    private Map<String, Object> body(ResponseEntity<String> response) throws Exception {
        return objectMapper.readValue(response.getBody(), new TypeReference<>() {});
    }

    private void changeRole(String accessToken, UserId userId, Role role) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/v1/admin/users/" + userId.getValue() + "/role"))
            .header("Content-Type", "application/json").header("Authorization", "Bearer " + accessToken)
            .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"role\":\"" + role + "\"}")).build();
        assertThat(HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).statusCode())
            .isEqualTo(200);
    }

    private String issueLink(String accessToken, UserId userId) {
        HttpHeaders headers = json();
        headers.setBearerAuth(accessToken);
        ResponseEntity<Map> response = http.exchange("/api/v1/admin/users/" + userId.getValue() + "/password-reset",
            HttpMethod.POST, new HttpEntity<>(Map.of("delivery", "LINK"), headers), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (String) response.getBody().get("link");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shows_the_account_and_its_history_newest_first_with_the_password_reset_row_and_no_secret() throws Exception {
        final User admin = newUser(Role.ADMIN);
        final User student = newUser(Role.STUDENT);
        final String adminToken = tokenOf(admin);
        changeRole(adminToken, student.getId(), Role.INSTRUCTOR);
        final String link = issueLink(adminToken, student.getId());

        ResponseEntity<String> response = detail(adminToken, student.getId().getValue().toString());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        Map<String, Object> body = body(response);
        assertThat(body).containsEntry("id", student.getId().getValue().toString())
            .containsEntry("email", student.getEmail().getValue())
            .containsEntry("role", "INSTRUCTOR").containsEntry("status", "ACTIVE")
            .containsEntry("demo", false).containsEntry("mustSetPassword", false);
        assertThat(Instant.parse((String) body.get("createdAt"))).isNotNull();
        List<Map<String, Object>> history = (List<Map<String, Object>>) body.get("history");
        assertThat(history).extracting(entry -> entry.get("action"))
            .containsExactly("PASSWORD_RESET_ISSUED", "ROLE_CHANGED");
        assertThat(history.get(0)).containsEntry("newValue", "LINK:PASSWORD_RESET")
            .containsEntry("previousValue", null).containsEntry("actorEmail", admin.getEmail().getValue());
        assertThat(history.get(1)).containsEntry("previousValue", "STUDENT").containsEntry("newValue", "INSTRUCTOR");
        assertThat(response.getBody()).doesNotContain(link.substring(link.lastIndexOf('/') + 1))
            .doesNotContain(admin.getId().getValue().toString())
            .doesNotContain("passwordHash").doesNotContain("tokenVersion").doesNotContain("$2a$");
    }

    @Test
    @SuppressWarnings("unchecked")
    void an_actor_whose_account_is_gone_reads_as_null_and_a_pending_staff_account_must_set_its_password()
        throws Exception {
        final User reader = newUser(Role.ADMIN);
        final User formerAdmin = newUser(Role.ADMIN);
        final String staffEmail = "staff-" + System.nanoTime() + "@example.com";
        HttpHeaders headers = json();
        headers.setBearerAuth(tokenOf(formerAdmin));
        assertThat(http.exchange("/api/v1/admin/users", HttpMethod.POST, new HttpEntity<>(Map.of("email", staffEmail,
            "firstName", "Ada", "lastName", "Lovelace", "role", "RECEPTIONIST"), headers), Map.class)
            .getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String staffId = jdbcTemplate.queryForObject(
            "SELECT BIN_TO_UUID(id) FROM auth_users WHERE email = ?", String.class, staffEmail);
        jdbcTemplate.update("DELETE FROM auth_refresh_tokens WHERE user_id = UUID_TO_BIN(?)",
            formerAdmin.getId().getValue().toString());
        jdbcTemplate.update("DELETE FROM auth_users WHERE id = UUID_TO_BIN(?)", formerAdmin.getId().getValue()
            .toString());

        Map<String, Object> body = body(detail(tokenOf(reader), staffId));

        assertThat(body).containsEntry("status", "PENDING_ACTIVATION").containsEntry("mustSetPassword", true)
            .containsEntry("firstName", "Ada");
        List<Map<String, Object>> history = (List<Map<String, Object>>) body.get("history");
        assertThat(history).singleElement().satisfies(entry -> assertThat(entry)
            .containsEntry("action", "USER_CREATED").containsEntry("newValue", "RECEPTIONIST")
            .containsEntry("actorEmail", null));
    }

    @Test
    @SuppressWarnings("unchecked")
    void keeps_only_the_latest_twenty_changes() throws Exception {
        final User admin = newUser(Role.ADMIN);
        final User student = newUser(Role.STUDENT);
        final String adminToken = tokenOf(admin);
        // Written straight to the table: a second role change of the same user cannot go through the API while
        // the first one's outbox row exists (uk_common_outbox_aggregate_event_type, V2).
        Instant base = Instant.parse("2026-12-01T00:00:00Z");
        for (int i = 0; i < 22; i++) {
            jdbcTemplate.update("INSERT INTO auth_user_audit (id, user_id, actor_id, action, previous_value,"
                    + " new_value, created_at) VALUES (UUID_TO_BIN(UUID()), UUID_TO_BIN(?), UUID_TO_BIN(?),"
                    + " 'ROLE_CHANGED', ?, ?, ?)",
                student.getId().getValue().toString(), admin.getId().getValue().toString(), "STEP" + i,
                "STEP" + (i + 1), java.sql.Timestamp.from(base.plusSeconds(i)));
        }

        List<Map<String, Object>> history = (List<Map<String, Object>>) body(
            detail(adminToken, student.getId().getValue().toString())).get("history");

        assertThat(history).hasSize(20);
        assertThat(history.get(0)).containsEntry("newValue", "STEP22");
        assertThat(history.get(19)).containsEntry("newValue", "STEP3");
    }

    @Test
    void only_an_admin_reads_it_and_an_unknown_or_malformed_id_is_refused() throws Exception {
        final User instructor = newUser(Role.INSTRUCTOR);
        final String adminToken = tokenOf(newUser(Role.ADMIN));

        assertThat(detail(tokenOf(instructor), instructor.getId().getValue().toString()).getStatusCode())
            .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(detail(null, instructor.getId().getValue().toString()).getStatusCode())
            .isEqualTo(HttpStatus.UNAUTHORIZED);
        ResponseEntity<String> unknown = detail(adminToken, UserId.generate().getValue().toString());
        assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(body(unknown)).containsEntry("code", "USER_NOT_FOUND");
        assertThat(detail(adminToken, "not-a-uuid").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
