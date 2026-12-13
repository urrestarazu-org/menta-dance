package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.menta.bff.infrastructure.integration.HtmlSections.mainOf;
import static com.menta.bff.infrastructure.integration.ManagementUsersStubs.USERS_API;
import static com.menta.bff.infrastructure.integration.ManagementUsersStubs.detail;
import static com.menta.bff.infrastructure.integration.ManagementUsersStubs.historyEntry;
import static com.menta.bff.infrastructure.integration.ManagementUsersStubs.stubDetail;
import static com.menta.bff.infrastructure.integration.ManagementUsersStubs.stubList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.client.WireMock;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MvcResult;

/**
 * The administrator's detail page of an account, {@code GET /gestion/usuarios/{id}} (#911), and the «Gestionar»
 * link of the users list that leads to it: who may see it, what each section renders for each account state, the
 * history (escaped, with unknown actors), the list state it carries and how each failure reads. Each case logs in for
 * real against the stubbed Auth API and reuses the session cookie.
 */
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Management user detail Integration Tests")
class ManagementUserDetailIntegrationTest extends BaseIntegrationTest {

    private static final String LIST = "/gestion/usuarios";
    private static final String ADA_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String OTHER_ID = "0a1b2c3d-1d2a-4e3b-9c4d-5b6f7c8e9f00";
    private static final String DETAIL = LIST + "/" + ADA_ID;

    private Cookie logIn(String role) throws Exception {
        return ManagementUsersStubs.logInWith(WIRE_MOCK_SERVER, mockMvc, TestAccessTokens.withRole(role));
    }

    private void stubAda(String status, boolean demo, boolean mustSetPassword, String history) {
        stubDetail(WIRE_MOCK_SERVER, ADA_ID, detail(ADA_ID, "ada@example.com", status, demo, mustSetPassword, history));
    }

    private MvcResult open(Cookie session, String url) throws Exception {
        return mockMvc.perform(get(url).cookie(session)).andReturn();
    }

    private String mainOfDetail(Cookie session) throws Exception {
        return mainOf(open(session, DETAIL).getResponse().getContentAsString());
    }

    /** The markup of one section, from its heading to the next one. */
    private static String section(String main, String headingId) {
        int start = main.indexOf("aria-labelledby=\"" + headingId + "\"");
        int end = main.indexOf("</section>", start);
        assertThat(start).as("section %s", headingId).isNotNegative();
        return main.substring(start, end);
    }

    // ---- access ----

    @ParameterizedTest(name = "{0} is refused")
    @ValueSource(strings = {"INSTRUCTOR", "RECEPTIONIST", "STUDENT"})
    @DisplayName("every other role gets a 403, and the API is never asked")
    void otherRolesAreRefused(String role) throws Exception {
        stubAda("ACTIVE", false, false, "");

        mockMvc.perform(get(DETAIL).cookie(logIn(role))).andExpect(status().isForbidden());

        WIRE_MOCK_SERVER.verify(0, getRequestedFor(urlEqualTo(USERS_API + "/" + ADA_ID)));
    }

    @Test
    @DisplayName("an anonymous visitor is sent to the login page")
    void anonymousGoesToLogin() throws Exception {
        mockMvc.perform(get(DETAIL)).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @DisplayName("the creation form's literal path still wins over the detail page")
    void newAccountFormStillWins() throws Exception {
        MvcResult result = open(logIn("ADMIN"), LIST + "/nuevo");

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(mainOf(result.getResponse().getContentAsString())).contains("Nueva cuenta");
        WIRE_MOCK_SERVER.verify(0, getRequestedFor(urlPathMatching(USERS_API + "/.+")));
    }

    // ---- the page ----

    @Test
    @DisplayName("asks the API with the admin's token and renders every section, landmarked, never cached")
    void rendersTheSections() throws Exception {
        stubAda("ACTIVE", false, false, "");

        MvcResult result = open(logIn("ADMIN"), DETAIL);

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        String main = mainOf(result.getResponse().getContentAsString());
        assertThat(main).containsPattern("<h1[^>]*class=\"[^\"]*break-all[^\"]*\"[^>]*>ada@example.com</h1>");
        for (String heading : new String[] {"Datos de la cuenta", "Rol", "Contraseña", "Historial de la cuenta"}) {
            assertThat(main).containsPattern("<h2[^>]*>" + heading + "</h2>");
        }
        String account = section(main, "account-heading");
        assertThat(account).contains("Ada Lovelace").contains("Recepcionista").contains("1 de octubre de 2026")
                .containsPattern("<span[^>]*class=\"badge badge-success\"[^>]*>Activo</span>")
                .containsPattern("<time[^>]*datetime=\"2026-10-01\"")
                .doesNotContain("todavía no eligió").doesNotContain("Cuenta de demostración");
        assertThat(main).contains("La persona elige su propia contraseña; tú nunca la conoces")
                .containsPattern("<label[^>]*for=\"role\"[^>]*>Rol</label>")
                .containsPattern("<option[^>]*value=\"RECEPTIONIST\"[^>]*selected[^>]*>")
                .containsPattern("<a[^>]*href=\"/gestion/usuarios\"[^>]*>Volver a usuarios</a>");
        // Three forms (role, email, link), each with its own CSRF field.
        assertThat(main.split("name=\"_csrf\"", -1).length - 1).isEqualTo(3);
        WIRE_MOCK_SERVER.verify(1, getRequestedFor(urlEqualTo(USERS_API + "/" + ADA_ID))
                .withHeader("Authorization", equalTo("Bearer " + TestAccessTokens.withRole("ADMIN"))));
    }

    @Test
    @DisplayName("ACTIVE: the password section offers the email and the link")
    void activeOffersTheResetActions() throws Exception {
        stubAda("ACTIVE", false, false, "");

        String password = section(mainOfDetail(logIn("ADMIN")), "password-heading");

        assertThat(password)
                .containsPattern("<form[^>]*action=\"/gestion/usuarios/" + ADA_ID + "/restablecer-contrasena\"")
                .containsPattern("<button[^>]*>Enviar por correo</button>")
                .containsPattern("<button[^>]*>Generar enlace</button>")
                .containsPattern("<input[^>]*name=\"delivery\"[^>]*value=\"EMAIL\"")
                .containsPattern("<input[^>]*name=\"delivery\"[^>]*value=\"LINK\"")
                .doesNotContain("activación").doesNotContain("No disponible");
    }

    @Test
    @DisplayName("PENDING_ACTIVATION: the same actions, worded for activation, and the password note")
    void pendingOffersActivation() throws Exception {
        stubAda("PENDING_ACTIVATION", false, true, "");

        String main = mainOfDetail(logIn("ADMIN"));

        assertThat(section(main, "account-heading")).contains("La persona todavía no eligió su contraseña.")
                .containsPattern("<span[^>]*class=\"badge badge-warning\"[^>]*>Pendiente de activación</span>");
        assertThat(section(main, "password-heading"))
                .containsPattern("<button[^>]*>Reenviar correo de activación</button>")
                .containsPattern("<button[^>]*>Generar enlace de activación</button>")
                .contains("Al activarla elige su contraseña.")
                .doesNotContain("No disponible");
    }

    @Test
    @DisplayName("PENDING_ACTIVATION from the public registration: its owner already chose a password")
    void pendingFromRegistrationDoesNotPromiseAPasswordChoice() throws Exception {
        stubAda("PENDING_ACTIVATION", false, false, "");

        String main = mainOfDetail(logIn("ADMIN"));

        assertThat(main).doesNotContain("todavía no eligió").doesNotContain("Al activarla elige su contraseña.");
        assertThat(section(main, "password-heading"))
                .containsPattern("<button[^>]*>Reenviar correo de activación</button>");
    }

    @Test
    @DisplayName("demo: no password actions, and why")
    void demoOffersNothing() throws Exception {
        stubAda("ACTIVE", true, false, "");

        String main = mainOfDetail(logIn("ADMIN"));

        assertThat(section(main, "account-heading")).contains("Cuenta de demostración.");
        assertThat(section(main, "password-heading")).contains("No disponible: las cuentas de demostración")
                .doesNotContain("<form").doesNotContain("<button");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"INACTIVE, Inactivo, badge-neutral", "SUSPENDED, Suspendido, badge-danger",
        "LOCKED, Bloqueado, badge-danger"})
    @DisplayName("a frozen account: no password actions, and why, naming its status")
    void frozenOffersNothing(String status, String label, String badge) throws Exception {
        stubAda(status, false, false, "");

        String main = mainOfDetail(logIn("ADMIN"));

        assertThat(section(main, "account-heading"))
                .containsPattern("<span[^>]*class=\"badge " + badge + "\"[^>]*>" + label + "</span>");
        assertThat(section(main, "password-heading"))
                .contains("No disponible: la cuenta está en estado «" + label + "»")
                .doesNotContain("<form").doesNotContain("<button");
        // The role change stays available whatever the status.
        assertThat(section(main, "role-heading")).containsPattern("<button[^>]*>Cambiar rol</button>");
    }

    // ---- history ----

    @Test
    @DisplayName("the history is an accessible table in Spanish, newest first, naming a gone actor neutrally")
    void historyTable() throws Exception {
        stubAda("ACTIVE", false, false, String.join(",",
                historyEntry("PASSWORD_RESET_ISSUED", null, "LINK:ACTIVATION", "root@example.com"),
                historyEntry("ROLE_CHANGED", "STUDENT", "INSTRUCTOR", null),
                historyEntry("PASSWORD_RESET_ISSUED", null, "EMAIL:PASSWORD_RESET", "root@example.com")));

        String history = section(mainOfDetail(logIn("ADMIN")), "history-heading");

        assertThat(history).containsPattern("<caption[^>]*>[^<]*del más reciente al más antiguo[^<]*</caption>");
        for (String column : new String[] {"Fecha", "Acción", "Detalle", "Quién"}) {
            assertThat(history).containsPattern("<th[^>]*scope=\"col\"[^>]*>" + column + "</th>");
        }
        assertThat(history).contains("13 de diciembre de 2026, 12:00")
                .containsPattern("<time[^>]*datetime=\"2026-12-13T15:00:00Z\"");
        int link = history.indexOf("Con enlace de activación");
        int role = history.indexOf("Alumno/a → Profesor/a");
        int email = history.indexOf("Por correo");
        assertThat(link).isPositive().isLessThan(role);
        assertThat(role).isLessThan(email);
        assertThat(history).contains("Restablecimiento de contraseña").contains("Cambio de rol")
                .contains("Cuenta eliminada/desconocida").contains("root@example.com")
                .doesNotContain("Todavía no hay cambios.");
    }

    @Test
    @DisplayName("without history the section says so, with no table")
    void emptyHistory() throws Exception {
        stubAda("ACTIVE", false, false, "");

        String history = section(mainOfDetail(logIn("ADMIN")), "history-heading");

        assertThat(history).contains("Todavía no hay cambios.").doesNotContain("<table");
    }

    @Test
    @DisplayName("hostile strings from the API are escaped everywhere: email, names, unknown actions and actors")
    void hostileStringsAreEscaped() throws Exception {
        String hostile = "<script>alert(1)</script>";
        stubDetail(WIRE_MOCK_SERVER, ADA_ID, detail(ADA_ID, "x\\\"><img src=x onerror=alert(1)>@example.com",
                "ACTIVE", false, false, historyEntry(hostile, "<b>old</b>", "<i>new</i>", hostile + "@example.com")));

        String main = mainOfDetail(logIn("ADMIN"));

        assertThat(main).doesNotContain(hostile).doesNotContain("<img src=x").doesNotContain("<b>old</b>")
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .contains("&lt;b&gt;old&lt;/b&gt; → &lt;i&gt;new&lt;/i&gt;");
    }

    // ---- list state ----

    @Test
    @DisplayName("the list state in the query string reaches every form and the way back, re-validated")
    void listStateIsCarried() throws Exception {
        stubAda("ACTIVE", false, false, "");

        String main = mainOf(mockMvc.perform(get(DETAIL).cookie(logIn("ADMIN")).param("filterRole", "INSTRUCTOR")
                .param("q", "ada l").param("page", "2")).andReturn().getResponse().getContentAsString());

        assertThat(main).containsPattern(
                "<a[^>]*href=\"/gestion/usuarios\\?role=INSTRUCTOR&amp;q=ada%20l&amp;page=2\"[^>]*>"
                        + "Volver a usuarios</a>");
        assertThat(main.split("name=\"filterRole\" value=\"INSTRUCTOR\"", -1).length - 1).isEqualTo(3);
        assertThat(main.split("name=\"q\" value=\"ada l\"", -1).length - 1).isEqualTo(3);
        assertThat(main.split("name=\"page\" value=\"2\"", -1).length - 1).isEqualTo(3);
    }

    @Test
    @DisplayName("an invalid list state is dropped, and a hostile one is escaped")
    void invalidListStateIsDropped() throws Exception {
        stubAda("ACTIVE", false, false, "");

        String main = mainOf(mockMvc.perform(get(DETAIL).cookie(logIn("ADMIN")).param("filterRole", "WIZARD")
                .param("page", "-3").param("q", "\"><script>x")).andReturn().getResponse().getContentAsString());

        assertThat(main).contains("name=\"filterRole\" value=\"\"").doesNotContain("value=\"null\"")
                .doesNotContain("WIZARD").doesNotContain("<script>x")
                .contains("name=\"q\" value=\"&quot;&gt;&lt;script&gt;x\"");
    }

    @Test
    @DisplayName("each row of the list links to its detail page, named by email, carrying the list state")
    void listRowsLinkToTheDetail() throws Exception {
        stubList(WIRE_MOCK_SERVER,
                row(ADA_ID, "ada@example.com", "\"Ada\"", "STUDENT"),
                row(OTHER_ID, "otra@example.com", "null", "ADMIN"));

        String main = mainOf(open(logIn("ADMIN"), LIST + "?role=STUDENT&q=ada").getResponse().getContentAsString());

        assertThat(main)
                .containsPattern("<a[^>]*class=\"btn btn-secondary\"[^>]*href=\"/gestion/usuarios/" + ADA_ID
                        + "\\?filterRole=STUDENT&amp;q=ada&amp;page=0\"[^>]*>\\s*Gestionar\\s*<span class=\"sr-only\">"
                        + " la cuenta de ada@example.com</span>\\s*</a>")
                .contains(" la cuenta de otra@example.com")
                .doesNotContain("<form method=\"post\"").doesNotContain("name=\"_csrf\"")
                .doesNotContainPattern("<th[^>]*>\\s*Cambiar rol\\s*</th>")
                .doesNotContainPattern("<th[^>]*>\\s*Contraseña\\s*</th>");
    }

    private static String row(String id, String email, String firstName, String role) {
        return ("{\"id\":\"%s\",\"email\":\"%s\",\"firstName\":%s,\"lastName\":null,\"role\":\"%s\","
                + "\"status\":\"ACTIVE\",\"demo\":false,\"createdAt\":\"2026-10-01T09:30:00Z\"}")
                .formatted(id, email, firstName, role);
    }

    // ---- failures ----

    @ParameterizedTest(name = "id {0}")
    @ValueSource(strings = {"not-a-uuid", "1", "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5g"})
    @DisplayName("an id that is not a UUID is the 404 notice, and the API is not asked")
    void malformedIdIsNotFound(String id) throws Exception {
        MockHttpServletResponse response = open(logIn("ADMIN"), LIST + "/" + id).getResponse();

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(mainOf(response.getContentAsString())).contains("No encontramos esa cuenta.")
                .contains("Volver a usuarios").doesNotContain("Reintentar");
        WIRE_MOCK_SERVER.verify(0, getRequestedFor(urlPathMatching(USERS_API + "/.+")));
    }

    @Test
    @DisplayName("an account the API does not know is the 404 notice, with no API detail")
    void unknownAccountIsNotFound() throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo(USERS_API + "/" + ADA_ID)).willReturn(aResponse()
                .withStatus(404).withHeader("Content-Type", "application/problem+json")
                .withBody("{\"code\":\"USER_NOT_FOUND\",\"detail\":\"secret-detail\"}")));

        MockHttpServletResponse response = open(logIn("ADMIN"), DETAIL).getResponse();

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(mainOf(response.getContentAsString())).contains("No encontramos esa cuenta.")
                .doesNotContain("secret-detail").doesNotContain("USER_NOT_FOUND");
    }

    @ParameterizedTest(name = "API status {0}")
    @ValueSource(ints = {401, 403, 429, 500, 503})
    @DisplayName("any other failure is the 503 notice with a retry link keeping the list state, nothing logged")
    void outageIsUnavailable(int apiStatus, CapturedOutput output) throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo(USERS_API + "/" + ADA_ID)).willReturn(aResponse()
                .withStatus(apiStatus).withHeader("Content-Type", "application/problem+json")
                .withBody("{\"code\":\"X\",\"detail\":\"secret-detail\"}")));

        MockHttpServletResponse response = mockMvc.perform(get(DETAIL).cookie(logIn("ADMIN")).param("q", "ada"))
                .andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(mainOf(response.getContentAsString())).contains("No pudimos cargar la cuenta")
                .containsPattern("<a[^>]*href=\"/gestion/usuarios/" + ADA_ID + "\\?q=ada\"[^>]*>Reintentar</a>")
                .containsPattern("<a[^>]*href=\"/gestion/usuarios\\?q=ada\"[^>]*>Volver a usuarios</a>")
                .doesNotContain("secret-detail");
        // MockMvc's own request dump is test tooling; the application's log lines must carry nothing personal.
        assertThat(output.getAll().lines().filter(line -> line.contains("c.m.b.")))
                .noneMatch(line -> line.contains("secret-detail") || line.contains("ada@example.com")
                        || line.contains(TestAccessTokens.withRole("ADMIN")));
    }

    @Test
    @DisplayName("an API that does not answer is the 503 notice")
    void transportFaultIsUnavailable() throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo(USERS_API + "/" + ADA_ID)).willReturn(
                aResponse().withFault(com.github.tomakehurst.wiremock.http.Fault.CONNECTION_RESET_BY_PEER)));

        assertThat(open(logIn("ADMIN"), DETAIL).getResponse().getStatus()).isEqualTo(503);
    }
}
