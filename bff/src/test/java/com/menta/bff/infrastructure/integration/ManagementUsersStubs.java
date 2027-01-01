package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import jakarta.servlet.http.Cookie;
import org.springframework.test.web.servlet.MockMvc;

/** Stubs of the Auth API (and, for the detail's subscriptions, the Billing API) shared by the users screens' tests. */
final class ManagementUsersStubs {

    static final String USERS_API = "/api/v1/admin/users";

    private ManagementUsersStubs() {
    }

    /** One account as {@code GET /api/v1/admin/users/{userId}} returns it. */
    static String detail(String id, String email, String status, boolean demo, boolean mustSetPassword,
            String historyItems) {
        return ("{\"id\":\"%s\",\"email\":\"%s\",\"firstName\":\"Ada\",\"lastName\":\"Lovelace\","
                + "\"role\":\"RECEPTIONIST\",\"status\":\"%s\",\"demo\":%s,\"mustSetPassword\":%s,"
                + "\"createdAt\":\"2026-10-01T09:30:00Z\",\"history\":[%s]}")
                .formatted(id, email, status, demo, mustSetPassword, historyItems);
    }

    static String historyEntry(String action, String previousValue, String newValue, String actorEmail) {
        return ("{\"action\":%s,\"previousValue\":%s,\"newValue\":%s,\"actorEmail\":%s,"
                + "\"occurredAt\":\"2026-12-13T15:00:00Z\"}")
                .formatted(json(action), json(previousValue), json(newValue), json(actorEmail));
    }

    private static String json(String value) {
        return value == null ? "null" : "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    static void stubDetail(WireMockServer server, String id, String body) {
        server.stubFor(WireMock.get(urlEqualTo(USERS_API + "/" + id)).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json").withBody(body)));
    }

    static void stubList(WireMockServer server, String... items) {
        server.stubFor(WireMock.get(urlPathEqualTo(USERS_API)).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("{\"items\":[%s],\"page\":0,\"size\":20,\"totalElements\":%d,\"totalPages\":1}"
                        .formatted(String.join(",", items), items.length))));
    }

    /**
     * The account has no subscriptions (#371): the detail page reads them from the Billing API, and without this stub
     * it shows its «No pudimos cargar las suscripciones» notice.
     */
    static void stubNoSubscriptions(WireMockServer server) {
        server.stubFor(WireMock.get(urlPathEqualTo("/api/v1/admin/billing/subscriptions")).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json").withBody("[]")));
    }

    static Cookie logInWith(WireMockServer server, MockMvc mockMvc, String accessToken) throws Exception {
        server.stubFor(WireMock.post(urlEqualTo("/api/v1/auth/login")).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json")
                .withHeader("X-Refresh-Token", "refresh-token-abc")
                .withBody("{\"access_token\": \"%s\", \"token_type\": \"Bearer\", \"expires_in\": 3600}"
                        .formatted(accessToken))));
        Cookie session = mockMvc.perform(post("/login").param("email", "user@example.com")
                        .param("password", "Password1").with(csrf()))
                .andReturn().getResponse().getCookie("SESSION");
        assertThat(session).isNotNull();
        return session;
    }
}
