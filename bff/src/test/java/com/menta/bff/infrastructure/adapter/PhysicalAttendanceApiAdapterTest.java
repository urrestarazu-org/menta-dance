package com.menta.bff.infrastructure.adapter;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.menta.bff.application.dto.AttendanceCheckInKind;
import com.menta.bff.application.dto.AttendanceHistory;
import com.menta.bff.application.dto.AttendanceRecord;
import com.menta.bff.application.port.out.PhysicalAttendanceApiClient;
import com.menta.bff.infrastructure.config.VirtualApiProperties;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.reactive.function.client.WebClient;

@WireMockTest
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("PhysicalAttendanceApiAdapter")
class PhysicalAttendanceApiAdapterTest {

    private static final String MY_ATTENDANCE = "/api/v1/physical/attendance/me";
    private static final String TOKEN = "access-token-abc";
    private static final Instant FROM = Instant.parse("2026-11-01T03:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-01T03:00:00Z");

    private static final String TWO_ATTENDANCES_BODY =
            """
            {"from": "2026-11-01T03:00:00Z", "to": "2026-12-01T03:00:00Z", "scheduledSessionCount": 4,
             "attended": 2, "absent": 0, "attendanceRate": 0.5, "sessions": [
              {"sessionId": "8d0b1c52-0000-4000-8000-000000000001", "scheduledAt": "2026-11-02T21:00:00Z",
               "courseName": "Salsa", "instructorName": "María", "status": "ATTENDED",
               "recordedAt": "2026-11-02T20:55:00Z", "kind": "QR"},
              {"sessionId": "8d0b1c52-0000-4000-8000-000000000002", "scheduledAt": "2026-11-09T21:00:00Z",
               "courseName": "Salsa", "instructorName": "María", "status": "ATTENDED",
               "recordedAt": "2026-11-09T21:10:00Z", "kind": "MANUAL"}]}
            """;

    private static final String ODD_ROWS_BODY =
            """
            {"sessions": [
              {"courseName": "Sin fecha", "status": "ATTENDED", "kind": "QR"},
              {"scheduledAt": "2026-11-03T21:00:00Z", "courseName": "Ausente", "status": "ABSENT", "kind": null},
              {"scheduledAt": "2026-11-04T21:00:00Z", "courseName": "Salsa", "status": "ATTENDED", "kind": "NFC"},
              {"scheduledAt": "2026-11-05T21:00:00Z", "status": "ATTENDED", "kind": null}]}
            """;

    private PhysicalAttendanceApiAdapter adapter;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wireMock) {
        VirtualApiProperties properties = new VirtualApiProperties();
        properties.setBaseUrl(wireMock.getHttpBaseUrl());
        properties.setTimeout(Duration.ofMillis(500));
        adapter = new PhysicalAttendanceApiAdapter(
                WebClient.builder().baseUrl(wireMock.getHttpBaseUrl()).build(), properties);
    }

    private static void stubBody(int status, String body) {
        stubFor(get(urlPathEqualTo(MY_ATTENDANCE)).willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", status < 300 ? "application/json" : "application/problem+json")
                .withBody(body)));
    }

    @Test
    @DisplayName("maps the attended total and each attendance with its scheduled instant, class and check-in")
    void mapsAttendances() {
        stubBody(200, TWO_ATTENDANCES_BODY);

        AttendanceHistory history = adapter.findMyAttendance(TOKEN, FROM, TO);

        assertThat(history.attended()).isEqualTo(2);
        assertThat(history.records()).containsExactly(
                new AttendanceRecord(Instant.parse("2026-11-02T21:00:00Z"), "Salsa", AttendanceCheckInKind.QR),
                new AttendanceRecord(Instant.parse("2026-11-09T21:00:00Z"), "Salsa", AttendanceCheckInKind.MANUAL));
    }

    @Test
    @DisplayName("sends the token only as a bearer, the range as ISO-8601 UTC instants with Z, only attended rows "
            + "and never a studentId")
    void sendsTheRequestTheApiExpects() {
        stubBody(200, TWO_ATTENDANCES_BODY);

        adapter.findMyAttendance(TOKEN, FROM, TO);

        verify(getRequestedFor(urlPathEqualTo(MY_ATTENDANCE))
                .withHeader("Authorization", equalTo("Bearer " + TOKEN))
                .withQueryParam("from", equalTo("2026-11-01T03:00:00Z"))
                .withQueryParam("to", equalTo("2026-12-01T03:00:00Z"))
                .withQueryParam("includeAbsent", equalTo("false"))
                .withQueryParam("studentId", absent())
                .withQueryParam("access_token", absent())
                .withHeader("Cookie", absent()));
    }

    @Test
    @DisplayName("an empty month is an empty list")
    void emptyMonth() {
        stubBody(200, "{\"from\": \"2026-11-01T03:00:00Z\", \"to\": \"2026-12-01T03:00:00Z\", "
                + "\"scheduledSessionCount\": 0, \"attended\": 0, \"absent\": 0, \"attendanceRate\": null, "
                + "\"sessions\": []}");

        AttendanceHistory history = adapter.findMyAttendance(TOKEN, FROM, TO);

        assertThat(history.attended()).isZero();
        assertThat(history.records()).isEmpty();
    }

    @Test
    @DisplayName("skips rows without a scheduled instant and absences, and reads an unknown or null check-in as none")
    void toleratesOddRows() {
        stubBody(200, ODD_ROWS_BODY);

        AttendanceHistory history = adapter.findMyAttendance(TOKEN, FROM, TO);

        assertThat(history.records()).containsExactly(
                new AttendanceRecord(Instant.parse("2026-11-04T21:00:00Z"), "Salsa", null),
                new AttendanceRecord(Instant.parse("2026-11-05T21:00:00Z"), null, null));
        assertThat(history.attended()).as("missing total falls back to the attended rows").isEqualTo(2);
    }

    @ParameterizedTest(name = "status {0} is unavailable")
    @ValueSource(ints = {400, 401, 403, 404, 429, 500, 503})
    @DisplayName("an error status is unavailable and neither the token nor the upstream body leak")
    void errorStatuses(int status, CapturedOutput output) {
        stubBody(status, "{\"status\":" + status + ",\"code\":\"INVALID_REQUEST\",\"detail\":\"secret-detail\"}");

        assertThatThrownBy(() -> adapter.findMyAttendance(TOKEN, FROM, TO))
                .isInstanceOf(PhysicalAttendanceApiClient.ServiceUnavailableException.class)
                .hasMessageNotContaining(TOKEN)
                .hasMessageNotContaining("secret-detail");
        assertThat(output.getAll()).doesNotContain(TOKEN).doesNotContain("secret-detail");
    }

    @Test
    @DisplayName("an unreadable, empty or session-less body is unavailable")
    void unusableBodies() {
        stubBody(200, "<html>not json</html>");
        assertThatThrownBy(() -> adapter.findMyAttendance(TOKEN, FROM, TO))
                .isInstanceOf(PhysicalAttendanceApiClient.ServiceUnavailableException.class);

        stubBody(200, "");
        assertThatThrownBy(() -> adapter.findMyAttendance(TOKEN, FROM, TO))
                .isInstanceOf(PhysicalAttendanceApiClient.ServiceUnavailableException.class);

        stubBody(200, "{\"from\": \"2026-11-01T03:00:00Z\", \"attended\": 0}");
        assertThatThrownBy(() -> adapter.findMyAttendance(TOKEN, FROM, TO))
                .isInstanceOf(PhysicalAttendanceApiClient.ServiceUnavailableException.class);
    }

    @Test
    @DisplayName("a dropped connection and a response slower than the timeout are unavailable, without the token")
    void transportErrorsAndTimeout(CapturedOutput output) {
        stubFor(get(urlPathEqualTo(MY_ATTENDANCE)).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
        assertThatThrownBy(() -> adapter.findMyAttendance(TOKEN, FROM, TO))
                .isInstanceOf(PhysicalAttendanceApiClient.ServiceUnavailableException.class)
                .hasMessageNotContaining(TOKEN);

        stubFor(get(urlPathEqualTo(MY_ATTENDANCE)).willReturn(aResponse().withStatus(200).withFixedDelay(2_000)
                .withHeader("Content-Type", "application/json").withBody("{\"sessions\": []}")));
        assertThatThrownBy(() -> adapter.findMyAttendance(TOKEN, FROM, TO))
                .isInstanceOf(PhysicalAttendanceApiClient.ServiceUnavailableException.class);
        assertThat(output.getAll()).doesNotContain(TOKEN);
    }
}
