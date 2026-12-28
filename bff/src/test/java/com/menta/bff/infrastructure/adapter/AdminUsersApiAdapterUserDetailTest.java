package com.menta.bff.infrastructure.adapter;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.menta.bff.application.dto.UserDetail;
import com.menta.bff.application.dto.UserHistoryEntry;
import com.menta.bff.application.dto.UserRole;
import com.menta.bff.application.dto.UserStatus;
import com.menta.bff.application.port.out.AdminUsersApiClient;
import com.menta.bff.infrastructure.config.AuthProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.reactive.function.client.WebClient;

@WireMockTest
@DisplayName("AdminUsersApiAdapter.getUser")
class AdminUsersApiAdapterUserDetailTest {

    private static final String USER_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String TOKEN = "access-token-abc";
    private static final String HISTORY_ENTRY = "{\"action\":\"ROLE_CHANGED\",\"previousValue\":\"STUDENT\","
            + "\"newValue\":\"INSTRUCTOR\",\"actorEmail\":null,\"occurredAt\":\"2026-12-13T15:00:00Z\"}";

    private AdminUsersApiAdapter adapter;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wireMock) {
        adapter = adapterWith(wireMock, Duration.ofSeconds(10));
    }

    private static AdminUsersApiAdapter adapterWith(WireMockRuntimeInfo wireMock, Duration timeout) {
        AuthProperties properties = new AuthProperties();
        properties.setBaseUrl(wireMock.getHttpBaseUrl());
        properties.setTimeout(timeout);
        return new AdminUsersApiAdapter(WebClient.builder().baseUrl(wireMock.getHttpBaseUrl()).build(), properties);
    }

    private static String body(String overrides, String history) {
        return ("{\"id\":\"" + USER_ID + "\",\"email\":\"ada@example.com\",\"firstName\":\"Ada\",\"lastName\":null,"
                + "\"role\":\"STUDENT\",\"status\":\"ACTIVE\",\"demo\":false,\"mustSetPassword\":true,"
                + "\"createdAt\":\"2026-10-01T09:30:00Z\",\"history\":[" + history + "]" + overrides + "}");
    }

    private static void stubReply(int status, String contentType, String body) {
        stubFor(get(urlPathMatching("/api/v1/admin/users/.*")).willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", contentType).withBody(body)));
    }

    @Test
    @DisplayName("gets the account with the bearer token and reads every field and the history")
    void readsTheDetail() {
        stubReply(200, "application/json", body("", HISTORY_ENTRY));

        UserDetail detail = adapter.getUser(TOKEN, USER_ID);

        assertThat(detail).isEqualTo(new UserDetail(USER_ID, "ada@example.com", "Ada", null, UserRole.STUDENT,
                UserStatus.ACTIVE, false, true, Instant.parse("2026-10-01T09:30:00Z"), List.of(
                        new UserHistoryEntry("ROLE_CHANGED", "STUDENT", "INSTRUCTOR", null,
                                Instant.parse("2026-12-13T15:00:00Z")))));
        verify(getRequestedFor(urlEqualTo("/api/v1/admin/users/" + USER_ID))
                .withHeader("Authorization", equalTo("Bearer " + TOKEN)));
    }

    @Test
    @DisplayName("the user id travels as an encoded path segment")
    void userIdIsEncoded() {
        stubReply(200, "application/json", body("", ""));

        adapter.getUser(TOKEN, "a/../b?x=1");

        verify(getRequestedFor(urlEqualTo("/api/v1/admin/users/a%2F..%2Fb%3Fx%3D1")));
    }

    @Test
    @DisplayName("a 404 USER_NOT_FOUND is the typed not-found failure; another 404 is unavailable")
    void notFound() {
        stubReply(404, "application/problem+json", "{\"code\":\"USER_NOT_FOUND\",\"detail\":\"secret\"}");
        assertThatThrownBy(() -> adapter.getUser(TOKEN, USER_ID))
                .isInstanceOf(AdminUsersApiClient.UserNotFoundException.class).hasMessageNotContaining("secret");

        stubReply(404, "text/html", "<html>nope</html>");
        assertThatThrownBy(() -> adapter.getUser(TOKEN, USER_ID))
                .isInstanceOf(AdminUsersApiClient.ServiceUnavailableException.class);
    }

    @Test
    @DisplayName("a 400 is an invalid request")
    void badRequest() {
        stubReply(400, "application/problem+json", "{\"code\":\"INVALID_REQUEST\"}");

        assertThatThrownBy(() -> adapter.getUser(TOKEN, USER_ID))
                .isInstanceOf(AdminUsersApiClient.InvalidRequestException.class);
    }

    @ParameterizedTest(name = "API status {0}")
    @ValueSource(ints = {201, 204, 401, 403, 409, 429, 500, 503})
    @DisplayName("any other status is unavailable")
    void otherStatuses(int status) {
        stubReply(status, "application/json", body("", ""));

        assertThatThrownBy(() -> adapter.getUser(TOKEN, USER_ID))
                .isInstanceOf(AdminUsersApiClient.ServiceUnavailableException.class);
    }

    static Stream<String> incompleteBodies() {
        return Stream.of(
                body(",\"id\":null", ""), body(",\"email\":null", ""), body(",\"role\":null", ""),
                body(",\"status\":null", ""), body(",\"demo\":null", ""), body(",\"mustSetPassword\":null", ""),
                body(",\"createdAt\":null", ""), body(",\"history\":null", ""), body(",\"role\":\"WIZARD\"", ""),
                body("", "null"), body("", "{\"action\":null,\"occurredAt\":\"2026-12-13T15:00:00Z\"}"),
                body("", "{\"action\":\" \",\"occurredAt\":\"2026-12-13T15:00:00Z\"}"),
                body("", "{\"action\":\"ROLE_CHANGED\",\"occurredAt\":null}"),
                "not json", "");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("incompleteBodies")
    @DisplayName("a 200 with an incomplete or unreadable body is unavailable")
    void incompleteBodiesAreUnavailable(String body) {
        stubReply(200, "application/json", body);

        assertThatThrownBy(() -> adapter.getUser(TOKEN, USER_ID))
                .isInstanceOf(AdminUsersApiClient.ServiceUnavailableException.class);
    }

    @Test
    @DisplayName("a transport fault or a reply slower than the timeout is unavailable")
    void transportFaultAndTimeout(WireMockRuntimeInfo wireMock) {
        stubFor(get(urlPathMatching("/api/v1/admin/users/.*"))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
        assertThatThrownBy(() -> adapter.getUser(TOKEN, USER_ID))
                .isInstanceOf(AdminUsersApiClient.ServiceUnavailableException.class);

        stubFor(get(urlPathMatching("/api/v1/admin/users/.*")).willReturn(aResponse().withStatus(200)
                .withHeader("Content-Type", "application/json").withBody(body("", "")).withFixedDelay(2000)));
        assertThatThrownBy(() -> adapterWith(wireMock, Duration.ofMillis(300)).getUser(TOKEN, USER_ID))
                .isInstanceOf(AdminUsersApiClient.ServiceUnavailableException.class);
    }
}
