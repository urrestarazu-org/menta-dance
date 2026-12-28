package com.menta.app.integration.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.User;
import com.menta.auth.domain.model.UserId;
import com.menta.auth.domain.model.UserProfile;
import com.menta.auth.domain.model.UserStatus;
import com.menta.auth.infrastructure.persistence.entity.UserAuditJpaEntity;
import com.menta.auth.infrastructure.persistence.repository.UserAuditJpaRepository;
import com.menta.shared.domain.vo.Email;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * End-to-end coverage of {@code PATCH /api/v1/admin/users/{userId}/profile} (#917) against real MySQL: the name
 * really changes (phone and birth date kept), the change is audited in the same commit, it shows in the detail
 * history, no session is closed, and the refusals (400, 401, 403, 404, demo) change nothing.
 */
class AdminUserProfileIntegrationTest extends AbstractAdminUserIntegrationTest {

    @Autowired private TestRestTemplate http;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserAuditJpaRepository auditRepository;
    @LocalServerPort private int port;

    private String tokenOf(User user) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return (String) http.exchange("/api/v1/auth/login", HttpMethod.POST, new HttpEntity<>(
            Map.of("email", user.getEmail().getValue(), "password", RAW_PASSWORD), headers), Map.class)
            .getBody().get("access_token");
    }

    private HttpResponse<String> patchProfile(String accessToken, String userId, String body) throws Exception {
        // java.net.http, not TestRestTemplate: the default HttpURLConnection-based factory rejects PATCH.
        HttpRequest.Builder request = HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/v1/admin/users/" + userId + "/profile"))
            .header("Content-Type", "application/json")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(body));
        if (accessToken != null) {
            request.header("Authorization", "Bearer " + accessToken);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String names(String first, String last) {
        return "{\"firstName\":\"" + first + "\",\"lastName\":\"" + last + "\"}";
    }

    private Map<String, Object> json(String body) throws Exception {
        return objectMapper.readValue(body, new TypeReference<>() {});
    }

    private User profiled(String first, String last) {
        String email = "profiled-" + System.nanoTime() + "@example.com";
        Instant now = Instant.now();
        return userRepository.save(User.rehydrate(
            UserId.generate(), Email.of(email), passwordEncoder.encode(RAW_PASSWORD), Role.STUDENT,
            UserStatus.ACTIVE, now, now, 1L, new UserProfile(first, last, "+5491112345678", null), false
        ));
    }

    private List<UserAuditJpaEntity> audit(User user) {
        return auditRepository.findByUserIdOrderByCreatedAtAsc(user.getId().getValue());
    }

    @Test
    void changes_the_name_keeps_phone_audits_it_and_shows_it_in_the_detail_history_without_closing_sessions()
        throws Exception {
        User admin = newUser(Role.ADMIN);
        User target = profiled("Ada", "Lovelace");
        String adminToken = tokenOf(admin);
        long versionBefore = userRepository.findById(target.getId()).orElseThrow().getTokenVersion();
        final String targetToken = tokenOf(target);

        HttpResponse<String> response = patchProfile(
            adminToken, target.getId().getValue().toString(), names("  Grace ", "Hopper")
        );

        assertThat(response.statusCode()).isEqualTo(200);
        Map<String, Object> body = json(response.body());
        assertThat(body.get("id")).isEqualTo(target.getId().getValue().toString());
        assertThat(body.get("firstName")).isEqualTo("Grace");
        assertThat(body.get("lastName")).isEqualTo("Hopper");
        assertThat(body.keySet()).doesNotContain("passwordHash", "tokenVersion", "phone");

        User stored = userRepository.findById(target.getId()).orElseThrow();
        assertThat(stored.getProfile()).contains(new UserProfile("Grace", "Hopper", "+5491112345678", null));
        assertThat(stored.getTokenVersion()).isEqualTo(versionBefore);

        List<UserAuditJpaEntity> audit = audit(target);
        assertThat(audit).hasSize(1);
        assertThat(audit.get(0).getAction()).isEqualTo("PROFILE_CHANGED");
        assertThat(audit.get(0).getActorId()).isEqualTo(admin.getId().getValue());
        assertThat(audit.get(0).getPreviousValue()).isEqualTo("Ada Lovelace");
        assertThat(audit.get(0).getNewValue()).isEqualTo("Grace Hopper");

        // The detail shows the entry, and the target's own session still works.
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(adminToken);
        ResponseEntity<String> detail = http.exchange(
            "/api/v1/admin/users/" + target.getId().getValue(), HttpMethod.GET, new HttpEntity<>(headers),
            String.class);
        Map<String, Object> detailBody = json(detail.getBody());
        assertThat(detailBody.get("firstName")).isEqualTo("Grace");
        List<Map<String, Object>> history = (List<Map<String, Object>>) detailBody.get("history");
        assertThat(history).hasSize(1);
        assertThat(history.get(0)).containsEntry("action", "PROFILE_CHANGED")
            .containsEntry("previousValue", "Ada Lovelace").containsEntry("newValue", "Grace Hopper")
            .containsEntry("actorEmail", admin.getEmail().getValue());
        HttpHeaders targetHeaders = new HttpHeaders();
        targetHeaders.setBearerAuth(targetToken);
        assertThat(http.exchange("/api/v1/users/me", HttpMethod.GET, new HttpEntity<>(targetHeaders), Map.class)
            .getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void gives_a_nameless_account_a_name_with_a_null_previous_value() throws Exception {
        User admin = newUser(Role.ADMIN);
        User nameless = newUser(Role.STUDENT);

        HttpResponse<String> response = patchProfile(
            tokenOf(admin), nameless.getId().getValue().toString(), names("Grace", "Hopper")
        );

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(userRepository.findById(nameless.getId()).orElseThrow().getProfile())
            .contains(new UserProfile("Grace", "Hopper", null, null));
        List<UserAuditJpaEntity> audit = audit(nameless);
        assertThat(audit).hasSize(1);
        assertThat(audit.get(0).getPreviousValue()).isNull();
        assertThat(audit.get(0).getNewValue()).isEqualTo("Grace Hopper");
    }

    @Test
    void the_same_name_is_an_idempotent_200_without_audit() throws Exception {
        User admin = newUser(Role.ADMIN);
        User target = profiled("Ada", "Lovelace");

        HttpResponse<String> response = patchProfile(
            tokenOf(admin), target.getId().getValue().toString(), names(" Ada", "Lovelace ")
        );

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(json(response.body()).get("firstName")).isEqualTo("Ada");
        assertThat(audit(target)).isEmpty();
    }

    @Test
    void accepts_names_of_100_characters_and_audits_them_whole() throws Exception {
        User admin = newUser(Role.ADMIN);
        User target = profiled("Ada", "Lovelace");
        String max = "x".repeat(100);

        HttpResponse<String> response = patchProfile(
            tokenOf(admin), target.getId().getValue().toString(), names(max, max)
        );

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(audit(target).get(0).getNewValue()).isEqualTo(max + " " + max);
    }

    @Test
    void invalid_names_are_400_and_change_nothing() throws Exception {
        User admin = newUser(Role.ADMIN);
        User target = profiled("Ada", "Lovelace");
        String adminToken = tokenOf(admin);
        String id = target.getId().getValue().toString();

        for (String body : List.of(
            names("   ", "Hopper"), names("Grace", ""), names("x".repeat(101), "Hopper"), "{}", "not json"
        )) {
            HttpResponse<String> response = patchProfile(adminToken, id, body);
            assertThat(response.statusCode()).as(body).isEqualTo(400);
            assertThat(json(response.body()).get("code")).isEqualTo("INVALID_REQUEST");
        }
        assertThat(patchProfile(adminToken, "not-a-uuid", names("Grace", "Hopper")).statusCode()).isEqualTo(400);

        assertThat(userRepository.findById(target.getId()).orElseThrow().getProfile())
            .contains(new UserProfile("Ada", "Lovelace", "+5491112345678", null));
        assertThat(audit(target)).isEmpty();
    }

    @Test
    void an_unknown_user_is_404() throws Exception {
        User admin = newUser(Role.ADMIN);

        HttpResponse<String> response = patchProfile(
            tokenOf(admin), UserId.generate().getValue().toString(), names("Grace", "Hopper")
        );

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(json(response.body()).get("code")).isEqualTo("USER_NOT_FOUND");
    }

    @Test
    void a_demo_account_is_409_user_is_demo_and_untouched() throws Exception {
        User admin = newUser(Role.ADMIN);
        Instant now = Instant.now();
        User demo = userRepository.save(User.rehydrate(
            UserId.generate(), Email.of("demo-" + System.nanoTime() + "@example.com"),
            passwordEncoder.encode(RAW_PASSWORD), Role.STUDENT, UserStatus.ACTIVE, now, now, 1L,
            new UserProfile("Demo", "Student", null, null), true
        ));

        HttpResponse<String> response = patchProfile(
            tokenOf(admin), demo.getId().getValue().toString(), names("Grace", "Hopper")
        );

        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(json(response.body()).get("code")).isEqualTo("USER_IS_DEMO");
        assertThat(userRepository.findById(demo.getId()).orElseThrow().getProfile())
            .contains(new UserProfile("Demo", "Student", null, null));
        assertThat(audit(demo)).isEmpty();
    }

    @Test
    void only_an_admin_may_change_a_name() throws Exception {
        User target = profiled("Ada", "Lovelace");
        String id = target.getId().getValue().toString();

        assertThat(patchProfile(null, id, names("Grace", "Hopper")).statusCode()).isEqualTo(401);
        for (Role role : List.of(Role.STUDENT, Role.INSTRUCTOR, Role.RECEPTIONIST)) {
            String token = tokenOf(newUser(role));
            assertThat(patchProfile(token, id, names("Grace", "Hopper")).statusCode()).as(role.name()).isEqualTo(403);
        }

        assertThat(userRepository.findById(target.getId()).orElseThrow().getProfile())
            .contains(new UserProfile("Ada", "Lovelace", "+5491112345678", null));
        assertThat(audit(target)).isEmpty();
    }
}
