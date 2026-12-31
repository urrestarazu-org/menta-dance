package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.client.WireMock;
import jakarta.servlet.http.Cookie;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The student's "Mis clases" page (#366): upcoming confirmed classes and the monthly attendance history,
 * through the rendered HTML against a WireMock-stubbed Physical API. The two sections resolve independently.
 *
 * <p>The application runs with the system clock, so the month the page defaults to is computed here with the
 * same academy zone; the stubbed sessions carry fixed instants, which the page words as they come.
 * </p>
 */
@DisplayName("My classes page integration tests")
class MyClassesPageIntegrationTest extends BaseIntegrationTest {

    private static final String PAGE = "/mis-clases";
    private static final String SESSIONS = "/api/v1/physical/sessions/me";
    private static final String ATTENDANCE = "/api/v1/physical/attendance/me";
    private static final ZoneId ACADEMY_ZONE = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final String UPCOMING_HEADING = "<h2 id=\"upcoming-classes-heading\">Próximas clases</h2>";
    private static final String ATTENDANCE_HEADING =
            "<h2 id=\"attendance-history-heading\">Historial de asistencia</h2>";
    /** ISO-8601 UTC instant with {@code Z}, as {@link java.time.Instant#toString()} writes it (fraction optional). */
    private static final String UTC_INSTANT = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z";

    private static final String SESSIONS_BODY =
            """
            {"from": "2027-01-01T00:00:00Z", "to": "2027-02-01T00:00:00Z", "sessions": [
              {"sessionId": "s-2", "courseId": "c-2", "courseName": "Bachata", "instructorName": "Juan",
               "scheduledAt": "2027-01-13T01:30:00Z", "checkInOpen": false, "assignmentType": "SINGLE"},
              {"sessionId": "s-1", "courseId": "c-1", "courseName": "Salsa en vivo", "instructorName": "María",
               "scheduledAt": "2027-01-11T21:00:00Z", "checkInOpen": false, "assignmentType": "MONTHLY"}]}
            """;

    private static final String ATTENDANCE_BODY =
            """
            {"from": "2026-11-01T03:00:00Z", "to": "2026-12-01T03:00:00Z", "scheduledSessionCount": 3,
             "attended": 2, "absent": 0, "attendanceRate": 0.6667, "sessions": [
              {"sessionId": "8d0b1c52-0000-4000-8000-000000000001", "scheduledAt": "2026-11-02T21:00:00Z",
               "courseName": "Salsa en vivo", "instructorName": "María", "status": "ATTENDED",
               "recordedAt": "2026-11-02T20:55:00Z", "kind": "QR"},
              {"sessionId": "8d0b1c52-0000-4000-8000-000000000002", "scheduledAt": "2026-11-18T01:30:00Z",
               "courseName": "Bachata", "instructorName": "Juan", "status": "ATTENDED",
               "recordedAt": "2026-11-18T01:40:00Z", "kind": "MANUAL"}]}
            """;

    private static final String EMPTY_ATTENDANCE_BODY =
            """
            {"from": "2026-11-01T03:00:00Z", "to": "2026-12-01T03:00:00Z", "scheduledSessionCount": 0,
             "attended": 0, "absent": 0, "attendanceRate": null, "sessions": []}
            """;

    private static void stubJson(String url, int status, String body) {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlPathEqualTo(url)).willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", status < 300 ? "application/json" : "application/problem+json")
                .withBody(body)));
    }

    private static void stubAll() {
        stubJson(SESSIONS, 200, SESSIONS_BODY);
        stubJson(ATTENDANCE, 200, ATTENDANCE_BODY);
    }

    private static YearMonth currentMonth() {
        return YearMonth.now(ACADEMY_ZONE);
    }

    private static String startOf(YearMonth month) {
        return month.atDay(1).atStartOfDay(ACADEMY_ZONE).toInstant().toString();
    }

    private Cookie logIn(String role) throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.post(urlEqualTo("/api/v1/auth/login")).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json")
                .withHeader("X-Refresh-Token", "refresh-token-abc")
                .withBody("{\"access_token\": \"%s\", \"token_type\": \"Bearer\", \"expires_in\": 3600}"
                        .formatted(TestAccessTokens.withRole(role)))));
        Cookie session = mockMvc.perform(post("/login").param("email", "user@example.com")
                        .param("password", "Password1").with(csrf()))
                .andReturn().getResponse().getCookie("SESSION");
        assertThat(session).isNotNull();
        return session;
    }

    private String studentPage(String query) throws Exception {
        String page = mockMvc.perform(get(PAGE + query).cookie(logIn("STUDENT")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString();
        return HtmlSections.mainOf(page);
    }

    @Test
    @DisplayName("a student sees the upcoming classes and the month's attendance, in the academy zone")
    void bothSections() throws Exception {
        stubAll();

        String main = studentPage("");

        assertThat(main).contains(UPCOMING_HEADING).contains(ATTENDANCE_HEADING)
                .contains("<caption").contains("scope=\"col\"")
                .contains("lunes 11 de enero").contains("martes 12 de enero").contains("22:30")
                .contains("lunes 2 de noviembre").contains("martes 17 de noviembre")
                .contains(">QR<").contains(">Manual<")
                .contains("Asististe a 2 clases en")
                .doesNotContain("No registramos asistencias").doesNotContain("No pudimos cargar");
        assertThat(main.indexOf("Salsa en vivo")).isLessThan(main.indexOf("Bachata"));
        String bearer = "Bearer " + TestAccessTokens.withRole("STUDENT");
        WIRE_MOCK_SERVER.verify(getRequestedFor(urlPathEqualTo(SESSIONS))
                .withHeader("Authorization", equalTo(bearer))
                .withQueryParam("from", matching(UTC_INSTANT)).withQueryParam("to", matching(UTC_INSTANT))
                .withQueryParam("studentId", absent()));
        WIRE_MOCK_SERVER.verify(getRequestedFor(urlPathEqualTo(ATTENDANCE))
                .withHeader("Authorization", equalTo(bearer))
                .withQueryParam("from", equalTo(startOf(currentMonth())))
                .withQueryParam("to", equalTo(startOf(currentMonth().plusMonths(1))))
                .withQueryParam("includeAbsent", equalTo("false"))
                .withQueryParam("studentId", absent()));
    }

    @Test
    @DisplayName("the page says the entry QR is shown in the Android app")
    void androidQrNotice() throws Exception {
        stubAll();

        assertThat(studentPage("")).contains("Tu código QR de ingreso se muestra en la app Android de Menta Dance.");
    }

    @Test
    @DisplayName("the month selector offers 12 labelled months with the current one selected by default")
    void monthSelectorDefaultsToTheCurrentMonth() throws Exception {
        stubAll();

        String main = studentPage("");

        assertThat(main).contains("<label class=\"field-label\" for=\"mes\">Mes</label>")
                .contains("<select class=\"field-input\" id=\"mes\" name=\"mes\"")
                .contains("method=\"get\"").contains(">Ver</button>");
        Matcher options = Pattern.compile("<option value=\"\\d{4}-\\d{2}\"").matcher(main);
        int count = 0;
        while (options.find()) {
            count++;
        }
        assertThat(count).isEqualTo(12);
        assertThat(main).contains("<option value=\"%s\" selected=\"selected\">".formatted(currentMonth()))
                .contains("<option value=\"%s\">".formatted(currentMonth().minusMonths(11)))
                .doesNotContain("<option value=\"%s\"".formatted(currentMonth().minusMonths(12)));
    }

    @Test
    @DisplayName("a chosen month is selected and asked from its first local midnight to the next month's")
    void chosenMonth() throws Exception {
        stubAll();
        YearMonth chosen = currentMonth().minusMonths(3);

        String main = studentPage("?mes=" + chosen);

        assertThat(main).contains("<option value=\"%s\" selected=\"selected\">".formatted(chosen));
        WIRE_MOCK_SERVER.verify(getRequestedFor(urlPathEqualTo(ATTENDANCE))
                .withQueryParam("from", equalTo(startOf(chosen)))
                .withQueryParam("to", equalTo(startOf(chosen.plusMonths(1)))));
    }

    @Test
    @DisplayName("an invalid month falls back to the current one instead of failing")
    void invalidMonthFallsBack() throws Exception {
        stubAll();

        String main = studentPage("?mes=not-a-month");

        assertThat(main).contains("<option value=\"%s\" selected=\"selected\">".formatted(currentMonth()));
        WIRE_MOCK_SERVER.verify(getRequestedFor(urlPathEqualTo(ATTENDANCE))
                .withQueryParam("from", equalTo(startOf(currentMonth()))));
    }

    @Test
    @DisplayName("a month without attendance says so in Spanish, with no table and no total")
    void emptyMonth() throws Exception {
        stubJson(SESSIONS, 200, SESSIONS_BODY);
        stubJson(ATTENDANCE, 200, EMPTY_ATTENDANCE_BODY);

        String main = studentPage("");

        assertThat(main).containsPattern("No registramos asistencias en [a-záéíóú]+ de \\d{4}\\.")
                .doesNotContain("Asististe a").doesNotContain("aria-label=\"Listado de asistencias\"");
    }

    @Test
    @DisplayName("no upcoming class says so and links the class catalog")
    void noUpcomingClasses() throws Exception {
        stubJson(SESSIONS, 200, "{\"sessions\": []}");
        stubJson(ATTENDANCE, 200, ATTENDANCE_BODY);

        String main = studentPage("");

        assertThat(main).contains("No tenés clases con lugar confirmado en los próximos 31 días.")
                .contains("href=\"/classes\"").doesNotContain("aria-label=\"Listado de próximas clases\"");
    }

    @Test
    @DisplayName("an upcoming-classes failure shows a notice there, never \"no classes\", and keeps the history")
    void upcomingUnavailable() throws Exception {
        stubJson(SESSIONS, 500, "{\"status\":500,\"code\":\"INTERNAL_ERROR\",\"detail\":\"secret-detail\"}");
        stubJson(ATTENDANCE, 200, ATTENDANCE_BODY);

        String main = studentPage("");

        assertThat(main).contains(UPCOMING_HEADING)
                .containsPattern("role=\"status\"[^>]*>\\s*<p>No pudimos cargar tus próximas clases en este momento\\. "
                        + "Probá de nuevo en unos minutos\\.</p>")
                .doesNotContain("No tenés clases con lugar confirmado")
                .doesNotContain("INTERNAL_ERROR").doesNotContain("secret-detail").doesNotContain("role=\"alert\"")
                .contains("lunes 2 de noviembre").contains("Asististe a 2 clases en");
    }

    @Test
    @DisplayName("an attendance failure shows a notice there, never \"no attendance\", and keeps the upcoming classes")
    void attendanceUnavailable() throws Exception {
        stubJson(SESSIONS, 200, SESSIONS_BODY);
        stubJson(ATTENDANCE, 503, "{\"status\":503,\"code\":\"INVALID_REQUEST\",\"detail\":\"secret-detail\"}");

        String main = studentPage("");

        assertThat(main).contains(ATTENDANCE_HEADING)
                .containsPattern("role=\"status\"[^>]*>\\s*<p>No pudimos cargar tu historial de asistencia en este "
                        + "momento\\. Probá de nuevo en unos minutos\\.</p>")
                .doesNotContain("No registramos asistencias").doesNotContain("secret-detail")
                .contains("<select class=\"field-input\" id=\"mes\"")
                .contains("lunes 11 de enero").contains("Salsa en vivo");
    }

    @Test
    @DisplayName("neither ids, raw upstream values, nor the tokens reach the HTML")
    void leaksNothing() throws Exception {
        stubAll();

        String page = mockMvc.perform(get(PAGE).cookie(logIn("STUDENT"))).andReturn().getResponse()
                .getContentAsString();

        assertThat(page).doesNotContain("8d0b1c52").doesNotContain("s-1\"").doesNotContain("\"sessionId\"")
                .doesNotContain("María").doesNotContain("ATTENDED").doesNotContain("MANUAL")
                .doesNotContain("MONTHLY").doesNotContain("0.6667")
                .doesNotContain(TestAccessTokens.withRole("STUDENT")).doesNotContain("refresh-token-abc");
    }

    @Test
    @DisplayName("text coming from the API is escaped, never rendered as markup")
    void escapesApiText() throws Exception {
        stubJson(SESSIONS, 200, SESSIONS_BODY.replace("Salsa en vivo", "<script>alert(1)</script>"));
        stubJson(ATTENDANCE, 200, ATTENDANCE_BODY.replace("Bachata", "<img src=x onerror=alert(2)>"));

        String main = studentPage("");

        assertThat(main).doesNotContain("<script>alert(1)</script>").doesNotContain("<img src=x")
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;").contains("&lt;img src=x onerror=alert(2)&gt;");
    }

    @ParameterizedTest(name = "a {0} gets a 403 and no Physical call")
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR", "RECEPTIONIST"})
    void staffIsForbidden(String role) throws Exception {
        stubAll();
        Cookie session = logIn(role);

        mockMvc.perform(get(PAGE).cookie(session)).andExpect(status().isForbidden());

        WIRE_MOCK_SERVER.verify(0, getRequestedFor(urlPathEqualTo(SESSIONS)));
        WIRE_MOCK_SERVER.verify(0, getRequestedFor(urlPathEqualTo(ATTENDANCE)));
    }

    @Test
    @DisplayName("an anonymous visitor is sent to the login and no Physical call is made")
    void anonymousGoesToLogin() throws Exception {
        stubAll();

        mockMvc.perform(get(PAGE)).andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));

        WIRE_MOCK_SERVER.verify(0, getRequestedFor(urlPathEqualTo(SESSIONS)));
        WIRE_MOCK_SERVER.verify(0, getRequestedFor(urlPathEqualTo(ATTENDANCE)));
    }

    @Test
    @DisplayName("the student's dashboard links to the page next to the physical classes")
    void dashboardLinksToMyClasses() throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo("/api/v1/billing/subscriptions/me")).willReturn(
                aResponse().withStatus(404).withHeader("Content-Type", "application/problem+json")
                        .withBody("{\"status\":404,\"code\":\"NO_SUBSCRIPTION\"}")));
        stubJson("/api/v1/virtual/courses/me/in-progress", 200, "[]");

        String main = HtmlSections.mainOf(mockMvc.perform(get("/dashboard").cookie(logIn("STUDENT")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        assertThat(main).contains("href=\"/mis-clases\"").contains(">Mis clases<");
        assertThat(main.indexOf("href=\"/mis-clases\"")).isGreaterThan(main.indexOf("href=\"/classes\""));
    }

    @Test
    @DisplayName("a staff dashboard does not offer a link it could not open")
    void staffDashboardHasNoLink() throws Exception {
        String main = HtmlSections.mainOf(mockMvc.perform(get("/dashboard").cookie(logIn("ADMIN")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        assertThat(main).doesNotContain("href=\"/mis-clases\"");
    }
}
