package com.menta.bff.infrastructure.adapter;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.menta.bff.application.dto.IssuedPasswordReset;
import com.menta.bff.application.dto.PasswordResetDelivery;
import com.menta.bff.application.dto.PasswordResetKind;
import com.menta.bff.application.port.out.AdminUsersApiClient;
import com.menta.bff.infrastructure.config.AuthProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.reactive.function.client.WebClient;

@WireMockTest
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("AdminUsersApiAdapter.issuePasswordReset")
class AdminUsersApiAdapterPasswordResetTest {

    private static final String USER_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String RESET_PATH = "/api/v1/admin/users/" + USER_ID + "/password-reset";
    private static final String TOKEN = "access-token-abc";
    private static final String LINK = "https://menta.example/restablecer-contrasena/raw-secret-token";
    private static final Instant EXPIRES_AT = Instant.parse("2026-12-13T16:00:00Z");
    private static final Duration GENEROUS_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration SHORT_TIMEOUT = Duration.ofMillis(300);

    private AdminUsersApiAdapter adapter;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wireMock) {
        adapter = adapterWith(wireMock, GENEROUS_TIMEOUT);
    }

    private static AdminUsersApiAdapter adapterWith(WireMockRuntimeInfo wireMock, Duration timeout) {
        AuthProperties properties = new AuthProperties();
        properties.setBaseUrl(wireMock.getHttpBaseUrl());
        properties.setTimeout(timeout);
        return new AdminUsersApiAdapter(WebClient.builder().baseUrl(wireMock.getHttpBaseUrl()).build(), properties);
    }

    private static void stubReply(int status, String contentType, String body) {
        stubFor(post(urlPathMatching("/api/v1/admin/users/.*")).willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", contentType).withBody(body)));
    }

    private static void stubProblem(int status, String code) {
        stubReply(status, "application/problem+json",
                "{\"type\":\"https://menta.dance/problems/x\",\"status\":%d,\"detail\":\"secret detail\",\"code\":\"%s\"}"
                        .formatted(status, code));
    }

    private static String answer(String delivery, String kind, String link) {
        return "{\"delivery\":\"%s\",\"kind\":\"%s\",\"link\":%s,\"expiresAt\":\"2026-12-13T16:00:00Z\"}"
                .formatted(delivery, kind, link == null ? "null" : "\"" + link + "\"");
    }

    @Test
    @DisplayName("posts the delivery with the bearer token and returns the link of a 200")
    void issuesALink(CapturedOutput output) {
        stubReply(200, "application/json", answer("LINK", "PASSWORD_RESET", LINK));

        IssuedPasswordReset issued = adapter.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.LINK);

        assertThat(issued).isEqualTo(new IssuedPasswordReset(
                PasswordResetDelivery.LINK, PasswordResetKind.PASSWORD_RESET, LINK, EXPIRES_AT));
        assertThat(issued.toString()).doesNotContain("raw-secret-token");
        verify(postRequestedFor(urlEqualTo(RESET_PATH))
                .withHeader("Authorization", equalTo("Bearer " + TOKEN))
                .withHeader("Content-Type", equalTo("application/json"))
                .withRequestBody(equalToJson("{\"delivery\": \"LINK\"}", false, false)));
        assertThat(output.getAll()).doesNotContain("raw-secret-token").doesNotContain(TOKEN);
    }

    @Test
    @DisplayName("an email is a 202 without a link, whatever the body says about one")
    void sendsAnEmail() {
        stubReply(202, "application/json", answer("EMAIL", "ACTIVATION", LINK));

        IssuedPasswordReset issued = adapter.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.EMAIL);

        assertThat(issued).isEqualTo(new IssuedPasswordReset(
                PasswordResetDelivery.EMAIL, PasswordResetKind.ACTIVATION, null, EXPIRES_AT));
        verify(postRequestedFor(urlEqualTo(RESET_PATH))
                .withRequestBody(equalToJson("{\"delivery\": \"EMAIL\"}", false, false)));
    }

    @Test
    @DisplayName("the user id travels as an encoded path segment")
    void userIdIsEncodedAsOneSegment() {
        stubReply(200, "application/json", answer("LINK", "PASSWORD_RESET", LINK));

        adapter.issuePasswordReset(TOKEN, "a/../b?x=1", PasswordResetDelivery.LINK);

        verify(postRequestedFor(urlEqualTo("/api/v1/admin/users/a%2F..%2Fb%3Fx%3D1/password-reset")));
    }

    @Test
    @DisplayName("a 404 USER_NOT_FOUND is the typed not-found failure")
    void userNotFound() {
        stubProblem(404, "USER_NOT_FOUND");

        assertThatThrownBy(() -> adapter.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.LINK))
                .isInstanceOf(AdminUsersApiClient.UserNotFoundException.class)
                .hasMessageNotContaining("secret").hasMessageNotContaining(TOKEN);
    }

    @Test
    @DisplayName("a 409 USER_IS_DEMO is the typed demo failure")
    void demo() {
        stubProblem(409, "USER_IS_DEMO");

        assertThatThrownBy(() -> adapter.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.EMAIL))
                .isInstanceOf(AdminUsersApiClient.UserIsDemoException.class)
                .hasMessageNotContaining("secret");
    }

    @Test
    @DisplayName("a 409 USER_NOT_ELIGIBLE_FOR_PASSWORD_RESET is the typed not-eligible failure")
    void notEligible() {
        stubProblem(409, "USER_NOT_ELIGIBLE_FOR_PASSWORD_RESET");

        assertThatThrownBy(() -> adapter.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.LINK))
                .isInstanceOf(AdminUsersApiClient.UserNotEligibleForPasswordResetException.class)
                .hasMessageNotContaining("secret");
    }

    @Test
    @DisplayName("a 400 is an invalid request")
    void badRequest() {
        stubProblem(400, "INVALID_REQUEST");

        assertThatThrownBy(() -> adapter.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.LINK))
                .isInstanceOf(AdminUsersApiClient.InvalidRequestException.class);
    }

    static Stream<Arguments> otherProblems() {
        return Stream.of(
                Arguments.of(404, "{\"code\":\"USER_IS_DEMO\"}"),
                Arguments.of(409, "{\"code\":\"SOMETHING_ELSE\"}"),
                Arguments.of(409, "{\"detail\":\"no code\"}"),
                Arguments.of(409, "<html>not json</html>"),
                Arguments.of(409, ""));
    }

    @ParameterizedTest(name = "[{index}] {0} with body {1} is unavailable")
    @MethodSource("otherProblems")
    @DisplayName("a 404 or 409 with another code, without a code or with an unreadable body is unavailable")
    void otherProblemsAreUnavailable(int status, String body) {
        stubReply(status, "application/problem+json", body);

        assertThatThrownBy(() -> adapter.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.LINK))
                .isInstanceOf(AdminUsersApiClient.ServiceUnavailableException.class);
    }

    @ParameterizedTest(name = "API status {0}")
    @ValueSource(ints = {401, 403, 429, 500, 503, 201, 204})
    @DisplayName("any other status is unavailable")
    void otherStatusesAreUnavailable(int status) {
        stubProblem(status, "SOMETHING");

        assertThatThrownBy(() -> adapter.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.LINK))
                .isInstanceOf(AdminUsersApiClient.ServiceUnavailableException.class);
    }

    @Test
    @DisplayName("a status that does not match the delivery is unavailable: 202 for a link, 200 for an email")
    void statusMustMatchTheDelivery() {
        stubReply(202, "application/json", answer("LINK", "PASSWORD_RESET", LINK));
        assertThatThrownBy(() -> adapter.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.LINK))
                .isInstanceOf(AdminUsersApiClient.ServiceUnavailableException.class);

        stubReply(200, "application/json", answer("EMAIL", "PASSWORD_RESET", null));
        assertThatThrownBy(() -> adapter.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.EMAIL))
                .isInstanceOf(AdminUsersApiClient.ServiceUnavailableException.class);
    }

    static Stream<String> unusableLinkAnswers() {
        return Stream.of(
                answer("LINK", "PASSWORD_RESET", null),
                answer("LINK", "PASSWORD_RESET", " "),
                answer("LINK", "PASSWORD_RESET", "javascript:alert(1)"),
                answer("LINK", "PASSWORD_RESET", "/restablecer-contrasena/relative"),
                answer("LINK", "PASSWORD_RESET", "https://exa mple.com/x"),
                answer("EMAIL", "PASSWORD_RESET", LINK),
                "{\"delivery\":\"LINK\",\"link\":\"" + LINK + "\",\"expiresAt\":\"2026-12-13T16:00:00Z\"}",
                "{\"delivery\":\"LINK\",\"kind\":\"ACTIVATION\",\"link\":\"" + LINK + "\"}",
                "{\"delivery\":\"LINK\",\"kind\":\"WHATEVER\",\"link\":\"" + LINK + "\"}",
                "not json",
                "");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("unusableLinkAnswers")
    @DisplayName("a 200 without a usable absolute link, kind or expiry is unavailable, and the link is not logged")
    void unusableAnswersAreUnavailable(String body, CapturedOutput output) {
        stubReply(200, "application/json", body);

        assertThatThrownBy(() -> adapter.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.LINK))
                .isInstanceOf(AdminUsersApiClient.ServiceUnavailableException.class)
                .hasMessageNotContaining("raw-secret-token");
        assertThat(output.getAll()).doesNotContain("raw-secret-token");
    }

    @Test
    @DisplayName("a transport fault is unavailable")
    void transportFault() {
        stubFor(post(urlPathMatching("/api/v1/admin/users/.*"))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        assertThatThrownBy(() -> adapter.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.LINK))
                .isInstanceOf(AdminUsersApiClient.ServiceUnavailableException.class);
    }

    @Test
    @DisplayName("a reply slower than the timeout is unavailable")
    void timeout(WireMockRuntimeInfo wireMock) {
        stubFor(post(urlPathMatching("/api/v1/admin/users/.*")).willReturn(aResponse().withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(answer("LINK", "PASSWORD_RESET", LINK)).withFixedDelay(2000)));

        assertThatThrownBy(() -> adapterWith(wireMock, SHORT_TIMEOUT)
                .issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.LINK))
                .isInstanceOf(AdminUsersApiClient.ServiceUnavailableException.class);
    }
}
