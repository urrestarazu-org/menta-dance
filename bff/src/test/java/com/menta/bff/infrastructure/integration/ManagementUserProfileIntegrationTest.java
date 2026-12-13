package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.patchRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.menta.bff.infrastructure.integration.HtmlSections.mainOf;
import static com.menta.bff.infrastructure.integration.ManagementUsersStubs.detail;
import static com.menta.bff.infrastructure.integration.ManagementUsersStubs.historyEntry;
import static com.menta.bff.infrastructure.integration.ManagementUsersStubs.stubDetail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The administrator's name edit page, {@code GET/POST /gestion/usuarios/{id}/editar} (#917) and the «Editar» button
 * of the detail page: who may use it, what it renders (accessible, escaped), what it sends to the Auth API, how each
 * answer comes back and what the detail shows afterwards. Each case logs in for real against the stubbed Auth API.
 */
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Management user profile edit Integration Tests")
class ManagementUserProfileIntegrationTest extends BaseIntegrationTest {

    private static final String LIST = "/gestion/usuarios";
    private static final String ADA_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String DETAIL = LIST + "/" + ADA_ID;
    private static final String EDIT = DETAIL + "/editar";
    private static final String PROFILE_API = "/api/v1/admin/users/" + ADA_ID + "/profile";
    private static final String NO_STORE = "no-store";

    private Cookie logIn(String role) throws Exception {
        return ManagementUsersStubs.logInWith(WIRE_MOCK_SERVER, mockMvc, TestAccessTokens.withRole(role));
    }

    private static void stubAda(boolean demo) {
        stubDetail(WIRE_MOCK_SERVER, ADA_ID, detail(ADA_ID, "ada@example.com", "ACTIVE", demo, false, ""));
    }

    private static void stubPatch(int status, String contentType, String body) {
        WIRE_MOCK_SERVER.stubFor(WireMock.patch(urlEqualTo(PROFILE_API)).willReturn(aResponse()
                .withStatus(status).withHeader("Content-Type", contentType).withBody(body)));
    }

    private static void stubUpdated(String first, String last) {
        stubPatch(200, "application/json",
                ("{\"id\":\"%s\",\"email\":\"ada@example.com\",\"firstName\":\"%s\",\"lastName\":\"%s\","
                        + "\"role\":\"RECEPTIONIST\",\"status\":\"ACTIVE\",\"demo\":false,"
                        + "\"createdAt\":\"2026-10-01T09:30:00Z\"}").formatted(ADA_ID, first, last));
    }

    private static void stubProblem(int status, String code) {
        stubPatch(status, "application/problem+json",
                "{\"type\":\"https://menta.dance/problems/x\",\"status\":%d,\"detail\":\"secret-detail\",\"code\":\"%s\"}"
                        .formatted(status, code));
    }

    private static MockHttpServletRequestBuilder submit(Cookie session, String first, String last) {
        MockHttpServletRequestBuilder request = post(EDIT).cookie(session).with(csrf());
        if (first != null) {
            request.param("firstName", first);
        }
        if (last != null) {
            request.param("lastName", last);
        }
        return request;
    }

    private static void verifyNoPatch() {
        WIRE_MOCK_SERVER.verify(0, patchRequestedFor(urlEqualTo(PROFILE_API)));
    }

    // ---- access ----

    @ParameterizedTest(name = "{0} is refused")
    @ValueSource(strings = {"INSTRUCTOR", "RECEPTIONIST", "STUDENT"})
    @DisplayName("every other role gets a 403 on both the page and the submission, and the API is never asked")
    void otherRolesAreRefused(String role) throws Exception {
        stubAda(false);
        stubUpdated("Grace", "Hopper");
        Cookie session = logIn(role);

        mockMvc.perform(get(EDIT).cookie(session)).andExpect(status().isForbidden());
        mockMvc.perform(submit(session, "Grace", "Hopper")).andExpect(status().isForbidden());

        verifyNoPatch();
    }

    @Test
    @DisplayName("an anonymous visitor is sent to the login page")
    void anonymousGoesToLogin() throws Exception {
        mockMvc.perform(get(EDIT)).andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @DisplayName("a submission without the CSRF token is refused")
    void csrfIsRequired() throws Exception {
        Cookie session = logIn("ADMIN");

        mockMvc.perform(post(EDIT).cookie(session).param("firstName", "Grace").param("lastName", "Hopper"))
                .andExpect(status().isForbidden());

        verifyNoPatch();
    }

    // ---- the button on the detail page ----

    @Test
    @DisplayName("the detail offers «Editar» in «Datos de la cuenta», with an accessible name and the list state")
    void detailOffersEdit() throws Exception {
        stubAda(false);
        Cookie session = logIn("ADMIN");

        String main = mainOf(mockMvc.perform(get(DETAIL + "?filterRole=STUDENT&q=ada&page=1").cookie(session))
                .andReturn().getResponse().getContentAsString());

        int start = main.indexOf("aria-labelledby=\"account-heading\"");
        String account = main.substring(start, main.indexOf("</section>", start));
        assertThat(account).containsPattern(
                "<a href=\"" + EDIT + "\\?filterRole=STUDENT&amp;q=ada&amp;page=1\""
                        + "[^>]*aria-label=\"Editar nombre y apellido\"[^>]*>Editar</a>");
        assertThat(main).doesNotContain("#912");
    }

    @Test
    @DisplayName("a demo account has no «Editar» button")
    void demoHasNoEditButton() throws Exception {
        stubAda(true);

        String main = mainOf(mockMvc.perform(get(DETAIL).cookie(logIn("ADMIN"))).andReturn().getResponse()
                .getContentAsString());

        assertThat(main).doesNotContain("/editar");
    }

    // ---- the form ----

    @Test
    @DisplayName("the form shows the current names, labelled, with a way back to the detail, and is never cached")
    void formShowsTheCurrentNames() throws Exception {
        stubAda(false);

        MvcResult result = mockMvc.perform(get(EDIT + "?filterRole=ADMIN&q=ada&page=2").cookie(logIn("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", NO_STORE))
                .andReturn();

        String main = mainOf(result.getResponse().getContentAsString());
        assertThat(main).contains("Editar nombre y apellido");
        assertThat(main).containsPattern("<label[^>]*for=\"firstName\"[^>]*>Nombre</label>");
        assertThat(main).containsPattern("<input[^>]*id=\"firstName\"[^>]*value=\"Ada\"");
        assertThat(main).containsPattern("<label[^>]*for=\"lastName\"[^>]*>Apellido</label>");
        assertThat(main).containsPattern("<input[^>]*id=\"lastName\"[^>]*value=\"Lovelace\"");
        assertThat(main).contains("action=\"" + EDIT + "\"");
        assertThat(main).contains("name=\"filterRole\" value=\"ADMIN\"").contains("name=\"q\" value=\"ada\"")
                .contains("name=\"page\" value=\"2\"");
        assertThat(main).containsPattern(
                "<a href=\"" + DETAIL + "\\?filterRole=ADMIN&amp;q=ada&amp;page=2\">Volver al detalle</a>");
        assertThat(main).doesNotContain("error-summary");
    }

    @Test
    @DisplayName("an account without name shows empty fields")
    void nameless() throws Exception {
        stubDetail(WIRE_MOCK_SERVER, ADA_ID, detail(ADA_ID, "ada@example.com", "ACTIVE", false, false, "")
                .replace("\"firstName\":\"Ada\",\"lastName\":\"Lovelace\"", "\"firstName\":null,\"lastName\":null"));

        String main = mainOf(mockMvc.perform(get(EDIT).cookie(logIn("ADMIN"))).andReturn().getResponse()
                .getContentAsString());

        assertThat(main).containsPattern("<input[^>]*id=\"firstName\"[^>]*value=\"\"");
        assertThat(main).containsPattern("<input[^>]*id=\"lastName\"[^>]*value=\"\"");
    }

    @Test
    @DisplayName("names with markup are escaped in the form")
    void namesAreEscaped() throws Exception {
        stubDetail(WIRE_MOCK_SERVER, ADA_ID, detail(ADA_ID, "ada@example.com", "ACTIVE", false, false, "")
                .replace("\"firstName\":\"Ada\"", "\"firstName\":\"<script>alert(1)</script>\""));

        String main = mainOf(mockMvc.perform(get(EDIT).cookie(logIn("ADMIN"))).andReturn().getResponse()
                .getContentAsString());

        assertThat(main).doesNotContain("<script>alert(1)</script>").contains("&lt;script&gt;alert(1)&lt;/script&gt;");
    }

    @Test
    @DisplayName("a demo account has no edit page: it goes back to the detail with a notice")
    void demoGoesBack() throws Exception {
        stubAda(true);
        Cookie session = logIn("ADMIN");

        mockMvc.perform(get(EDIT).cookie(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(DETAIL));
    }

    @ParameterizedTest(name = "id [{0}]")
    @ValueSource(strings = {"not-a-uuid", "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5g"})
    @DisplayName("an id that is not a UUID is a 404 notice, on the page and on the submission")
    void malformedId(String id) throws Exception {
        Cookie session = logIn("ADMIN");

        MockHttpServletResponse page = mockMvc.perform(get(LIST + "/" + id + "/editar").cookie(session))
                .andReturn().getResponse();
        MockHttpServletResponse sent = mockMvc.perform(post(LIST + "/" + id + "/editar").cookie(session).with(csrf())
                .param("firstName", "Grace").param("lastName", "Hopper")).andReturn().getResponse();

        assertThat(page.getStatus()).isEqualTo(404);
        assertThat(page.getContentAsString()).contains("No encontramos esa cuenta.");
        assertThat(sent.getStatus()).isEqualTo(404);
        assertThat(sent.getContentAsString()).contains("No encontramos esa cuenta.");
        verifyNoPatch();
    }

    @Test
    @DisplayName("an account the API does not know is a 404 notice; an outage is a 503 notice with a retry link")
    void detailFailures() throws Exception {
        Cookie session = logIn("ADMIN");
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo("/api/v1/admin/users/" + ADA_ID)).willReturn(aResponse()
                .withStatus(404).withHeader("Content-Type", "application/problem+json")
                .withBody("{\"code\":\"USER_NOT_FOUND\"}")));
        assertThat(mockMvc.perform(get(EDIT).cookie(session)).andReturn().getResponse().getStatus()).isEqualTo(404);

        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo("/api/v1/admin/users/" + ADA_ID)).willReturn(aResponse()
                .withStatus(503)));
        MockHttpServletResponse unavailable = mockMvc.perform(get(EDIT).cookie(session)).andReturn().getResponse();
        assertThat(unavailable.getStatus()).isEqualTo(503);
        assertThat(unavailable.getContentAsString()).contains("href=\"" + EDIT + "\"").contains("Reintentar");
    }

    // ---- the submission ----

    @Test
    @DisplayName("saves the trimmed names with the bearer token, then goes to the detail with a one-time confirmation")
    void saves(CapturedOutput output) throws Exception {
        stubAda(false);
        stubUpdated("Grace", "Hopper");
        Cookie session = logIn("ADMIN");

        MvcResult result = mockMvc.perform(submit(session, "  Grace ", "Hopper  ")
                        .param("filterRole", "ADMIN").param("q", "ada").param("page", "2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Cache-Control", NO_STORE))
                .andExpect(redirectedUrl(DETAIL + "?filterRole=ADMIN&q=ada&page=2"))
                .andReturn();

        WIRE_MOCK_SERVER.verify(1, patchRequestedFor(urlEqualTo(PROFILE_API))
                .withHeader("Authorization", equalTo("Bearer " + TestAccessTokens.withRole("ADMIN")))
                .withRequestBody(equalToJson("{\"firstName\":\"Grace\",\"lastName\":\"Hopper\"}")));
        Object flash = result.getFlashMap().get("profileUpdated");
        assertThat(flash).isEqualTo("Actualizamos el nombre de la cuenta: Grace Hopper.");
        String redirected = DETAIL + "?filterRole=ADMIN&q=ada&page=2";
        String first = mainOf(mockMvc.perform(get(redirected).cookie(session)).andReturn().getResponse()
                .getContentAsString());
        String second = mainOf(mockMvc.perform(get(redirected).cookie(session)).andReturn().getResponse()
                .getContentAsString());
        assertThat(first).containsPattern(
                "<[^>]*role=\"status\"[^>]*>\\s*<p>Actualizamos el nombre de la cuenta: Grace Hopper.</p>");
        assertThat(second).doesNotContain("Actualizamos el nombre");
        assertThat(output.getAll()).doesNotContain("Grace").doesNotContain("Hopper");
    }

    @ParameterizedTest(name = "[{index}] first [{0}] last [{1}]")
    @CsvSource(value = {"'',Hopper,Ingresá el nombre", "Grace,'  ',Ingresá el apellido",
        "'  ','  ',Ingresá el nombre"})
    @DisplayName("a blank name comes back to the form with an accessible error summary and field errors, and no call")
    void blankNames(String first, String last, String message) throws Exception {
        Cookie session = logIn("ADMIN");

        MockHttpServletResponse response = mockMvc.perform(submit(session, first, last)).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(200);
        String main = mainOf(response.getContentAsString());
        assertThat(main).contains("data-error-summary").contains(message).contains("class=\"field-error\"");
        assertThat(main).contains("aria-invalid=\"true\"").contains("aria-describedby=");
        verifyNoPatch();
    }

    @Test
    @DisplayName("a name over 100 characters comes back with a field error, keeps what was typed and makes no call")
    void tooLong() throws Exception {
        String longName = "x".repeat(101);

        MockHttpServletResponse response = mockMvc.perform(submit(logIn("ADMIN"), longName, "Hopper")).andReturn()
                .getResponse();

        String main = mainOf(response.getContentAsString());
        assertThat(main).contains("El nombre no puede superar los 100 caracteres").contains(longName);
        verifyNoPatch();
    }

    @Test
    @DisplayName("typed markup is escaped when the form comes back")
    void typedMarkupIsEscaped() throws Exception {
        MockHttpServletResponse response = mockMvc.perform(submit(logIn("ADMIN"), "<b>x</b>", "")).andReturn()
                .getResponse();

        String main = mainOf(response.getContentAsString());
        assertThat(main).doesNotContain("<b>x</b>").contains("&lt;b&gt;x&lt;/b&gt;");
    }

    @Test
    @DisplayName("a demo account refused by the API goes back to the detail with the message, nothing from the API")
    void demoRefusedByTheApi() throws Exception {
        stubProblem(409, "USER_IS_DEMO");

        MvcResult result = mockMvc.perform(submit(logIn("ADMIN"), "Grace", "Hopper"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(DETAIL))
                .andReturn();

        assertThat(result.getFlashMap().get("profileError"))
                .isEqualTo("Las cuentas de demostración no admiten cambiar el nombre.");
        assertThat(result.getFlashMap().toString()).doesNotContain("secret-detail");
    }

    @Test
    @DisplayName("an account the API does not know is a 404 notice")
    void unknownAccount() throws Exception {
        stubProblem(404, "USER_NOT_FOUND");

        MockHttpServletResponse response = mockMvc.perform(submit(logIn("ADMIN"), "Grace", "Hopper")).andReturn()
                .getResponse();

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).contains("No encontramos esa cuenta.")
                .doesNotContain("secret-detail");
    }

    @Test
    @DisplayName("names the API refuses come back to the form with a general error and what was typed")
    void refusedByTheApi() throws Exception {
        stubProblem(400, "INVALID_REQUEST");

        MockHttpServletResponse response = mockMvc.perform(submit(logIn("ADMIN"), "Grace", "Hopper")).andReturn()
                .getResponse();

        assertThat(response.getStatus()).isEqualTo(400);
        String main = mainOf(response.getContentAsString());
        assertThat(main).contains("Revisá los datos e intentá de nuevo.").contains("value=\"Grace\"")
                .doesNotContain("secret-detail");
    }

    @ParameterizedTest(name = "API status {0}")
    @ValueSource(ints = {401, 403, 429, 500, 503})
    @DisplayName("an outage comes back to the form as a 503 notice with what was typed, and leaks nothing")
    void outage(int apiStatus) throws Exception {
        stubPatch(apiStatus, "application/problem+json", "{\"detail\":\"secret-detail\"}");

        MockHttpServletResponse response = mockMvc.perform(submit(logIn("ADMIN"), "Grace", "Hopper")).andReturn()
                .getResponse();

        assertThat(response.getStatus()).isEqualTo(503);
        String main = mainOf(response.getContentAsString());
        assertThat(main).contains("No pudimos guardar el nombre. Probá de nuevo en unos minutos.")
                .contains("value=\"Grace\"").doesNotContain("secret-detail");
    }

    @Test
    @DisplayName("the history of the detail words the name change in Spanish")
    void historyShowsTheChange() throws Exception {
        stubDetail(WIRE_MOCK_SERVER, ADA_ID, detail(ADA_ID, "ada@example.com", "ACTIVE", false, false,
                historyEntry("PROFILE_CHANGED", "Ada Lovelace", "Grace Hopper", "root@example.com")));

        String main = mainOf(mockMvc.perform(get(DETAIL).cookie(logIn("ADMIN"))).andReturn().getResponse()
                .getContentAsString());

        assertThat(main).contains("Cambio de nombre").contains("Ada Lovelace → Grace Hopper");
    }
}
