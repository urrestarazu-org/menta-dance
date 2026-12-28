package com.menta.app.integration.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.menta.app.outbox.OutboxBlacklistReconciler;
import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.User;
import com.menta.auth.infrastructure.persistence.entity.OutboxRowJpaEntity;
import com.menta.shared.outbox.OutboxStatus;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * A refresh token that was already rotated is presented at logout (#918): the family is revoked, the user's token
 * version is bumped, and the {@code auth.RefreshRevoked} event must carry what the reconciler needs to project that
 * version, so the previous access token stops authorizing.
 */
class CompromisedRefreshRevocationIntegrationTest extends AbstractAdminUserIntegrationTest {

    private static final String ADMIN_PROBE = "/api/v1/admin/probe";
    private static final String REFRESH_HEADER = "X-Refresh-Token";

    @Autowired private TestRestTemplate http;
    @Autowired private OutboxBlacklistReconciler reconciler;

    @Test
    void logout_with_an_already_used_refresh_projects_the_bumped_version_and_kills_the_previous_access_token() {
        User admin = newUser(Role.ADMIN);
        HttpHeaders json = new HttpHeaders();
        json.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> login = http.exchange("/api/v1/auth/login", HttpMethod.POST,
            new HttpEntity<>(Map.of("email", admin.getEmail().getValue(), "password", RAW_PASSWORD), json),
            Map.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String accessToken = (String) login.getBody().get("access_token");
        String firstRefresh = login.getHeaders().getFirst(REFRESH_HEADER);
        long versionBefore = userRepository.findById(admin.getId()).orElseThrow().getTokenVersion();
        assertThat(probeStatus(accessToken)).isNotEqualTo(HttpStatus.UNAUTHORIZED);

        // Rotating once leaves firstRefresh USED; presenting it again is the compromise signal.
        assertThat(postWithRefresh("/api/v1/auth/refresh", null, firstRefresh)).isEqualTo(HttpStatus.OK);
        assertThat(postWithRefresh("/api/v1/auth/logout", accessToken, firstRefresh))
            .isEqualTo(HttpStatus.UNAUTHORIZED);

        assertThat(userRepository.findById(admin.getId()).orElseThrow().getTokenVersion())
            .isEqualTo(versionBefore + 1);
        reconciler.processBatch();
        List<OutboxRowJpaEntity> events = outboxRowJpaRepository.findAll().stream()
            .filter(row -> "auth.RefreshRevoked".equals(row.getEventType())).toList();
        assertThat(events).hasSize(1);
        assertThat(events.get(0).getStatus()).isEqualTo(OutboxStatus.COMPLETED);
        assertThat(projectedVersions).containsEntry(admin.getId().getValue().toString(), versionBefore + 1);
        assertThat(probeStatus(accessToken)).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private HttpStatus postWithRefresh(String url, String bearer, String refreshToken) {
        HttpHeaders headers = new HttpHeaders();
        if (bearer != null) {
            headers.setBearerAuth(bearer);
        }
        headers.set(REFRESH_HEADER, refreshToken);
        return HttpStatus.valueOf(http.exchange(url, HttpMethod.POST, new HttpEntity<>(headers), Map.class)
            .getStatusCode().value());
    }

    private HttpStatus probeStatus(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        return HttpStatus.valueOf(http.exchange(ADMIN_PROBE, HttpMethod.GET, new HttpEntity<>(headers), Map.class)
            .getStatusCode().value());
    }
}
