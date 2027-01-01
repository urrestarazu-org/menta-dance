package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.menta.bff.infrastructure.integration.HtmlSections.mainOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The administrator's password reset, {@code POST /gestion/usuarios/{id}/restablecer-contrasena} and its two
 * forms in each row of the users list (#911): who may use it, what the list renders for it, what it sends to the
 * Auth API, how the email answer comes back to the list, how the link is shown once, and how each failure reads.
 * Each case logs in for real against the stubbed Auth API and reuses the session cookie.
 */
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Management password reset Integration Tests")
class ManagementUserPasswordResetIntegrationTest extends BaseIntegrationTest {

    private static final String LIST = "/gestion/usuarios";
    private static final String USERS_API = "/api/v1/admin/users";
    private static final String ADA_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String OTHER_ID = "0a1b2c3d-1d2a-4e3b-9c4d-5b6f7c8e9f00";
    private static final String ADA_DETAIL = LIST + "/" + ADA_ID;
    private static final String RESET_URL = ADA_DETAIL + "/restablecer-contrasena";
    private static final String RESET_API = USERS_API + "/" + ADA_ID + "/password-reset";
    private static final String SECRET = "raw-secret-token-value";
    private static final String LINK = "https://menta.example/restablecer-contrasena/" + SECRET;

    private static String account(String id, String email) {
        return ("{\"id\":\"%s\",\"email\":\"%s\",\"firstName\":\"Ada\",\"lastName\":\"Lovelace\",\"role\":\"STUDENT\","
                + "\"status\":\"ACTIVE\",\"demo\":false,\"createdAt\":\"2026-10-01T09:30:00Z\"}").formatted(id, email);
    }

    private static void stubList(String... items) {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlPathEqualTo(USERS_API)).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("{\"items\":[%s],\"page\":0,\"size\":20,\"totalElements\":%d,\"totalPages\":1}"
                        .formatted(String.join(",", items), items.length))));
        // Every outcome now comes back to the account's detail page (#911).
        ManagementUsersStubs.stubDetail(WIRE_MOCK_SERVER, ADA_ID,
                ManagementUsersStubs.detail(ADA_ID, "ada@example.com", "ACTIVE", false, false, ""));
    }

    private static void stubReset(int status, String contentType, String body) {
        WIRE_MOCK_SERVER.stubFor(WireMock.post(urlPathMatching(USERS_API + "/.*/password-reset")).willReturn(
                aResponse().withStatus(status).withHeader("Content-Type", contentType).withBody(body)));
    }

    private static void stubLink(String kind) {
        stubReset(200, "application/json", ("{\"delivery\":\"LINK\",\"kind\":\"%s\",\"link\":\"%s\","
                + "\"expiresAt\":\"2026-12-13T16:00:00Z\"}").formatted(kind, LINK));
    }

    private static void stubEmail(String kind) {
        stubReset(202, "application/json", ("{\"delivery\":\"EMAIL\",\"kind\":\"%s\",\"link\":null,"
                + "\"expiresAt\":\"2026-12-13T16:00:00Z\"}").formatted(kind));
    }

    private static void stubProblem(int status, String code) {
        stubReset(status, "application/problem+json",
                "{\"type\":\"https://menta.dance/problems/x\",\"status\":%d,\"detail\":\"secret-detail\","
                        .formatted(status) + "\"code\":\"%s\"}".formatted(code));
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

    private static MockHttpServletRequestBuilder reset(Cookie session, String delivery) {
        return post(RESET_URL).cookie(session).with(csrf()).param("delivery", delivery)
                .param("email", "ada@example.com");
    }

    private String listOf(Cookie session) throws Exception {
        return mainOf(mockMvc.perform(get(LIST).cookie(session)).andReturn().getResponse().getContentAsString());
    }

    private String detailOf(Cookie session) throws Exception {
        return mainOf(mockMvc.perform(get(ADA_DETAIL).cookie(session)).andReturn().getResponse()
                .getContentAsString());
    }

    private static void verifyNoResetRequested() {
        WIRE_MOCK_SERVER.verify(0, postRequestedFor(urlPathMatching(USERS_API + "/.*/password-reset")));
    }

    private static String alertWith(String message) {
        return "<[^>]*role=\"alert\"[^>]*>\\s*<p>" + message + "</p>";
    }

    // ---- access ----

    @ParameterizedTest(name = "{0} is refused")
    @ValueSource(strings = {"INSTRUCTOR", "RECEPTIONIST", "STUDENT"})
    @DisplayName("every other role gets a 403, and the API is never asked")
    void otherRolesAreRefused(String role) throws Exception {
        stubLink("PASSWORD_RESET");

        mockMvc.perform(reset(logIn(role), "LINK")).andExpect(status().isForbidden());

        verifyNoResetRequested();
    }

    @Test
    @DisplayName("an anonymous visitor is sent to the login page, and the API is not asked")
    void anonymousGoesToLogin() throws Exception {
        mockMvc.perform(post(RESET_URL).with(csrf()).param("delivery", "LINK"))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));

        verifyNoResetRequested();
    }

    @Test
    @DisplayName("a submission without a CSRF token is refused even for an administrator")
    void submissionNeedsCsrf() throws Exception {
        stubLink("PASSWORD_RESET");

        mockMvc.perform(post(RESET_URL).cookie(logIn("ADMIN")).param("delivery", "LINK"))
                .andExpect(status().isForbidden());

        verifyNoResetRequested();
    }

    // ---- email ----

    @Test
    @DisplayName("email: posts the delivery with the admin's token and redirects to the detail page, keeping the state")
    void emailRedirectsToTheDetail() throws Exception {
        stubEmail("PASSWORD_RESET");

        MvcResult result = mockMvc.perform(reset(logIn("ADMIN"), "EMAIL")
                        .param("filterRole", "INSTRUCTOR").param("q", "ada lovelace").param("page", "2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(ADA_DETAIL + "?filterRole=INSTRUCTOR&q=ada%20lovelace&page=2")).andReturn();

        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        WIRE_MOCK_SERVER.verify(1, postRequestedFor(urlEqualTo(RESET_API))
                .withHeader("Authorization", equalTo("Bearer " + TestAccessTokens.withRole("ADMIN")))
                .withRequestBody(equalToJson("{\"delivery\":\"EMAIL\"}")));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "PASSWORD_RESET, Enviamos el correo de restablecimiento a ada@example.com.",
        "ACTIVATION, Enviamos el correo de activación a ada@example.com."})
    @DisplayName("email: the detail page confirms once, in a status region, which email was sent and to whom")
    void emailConfirmationOnce(String kind, String message) throws Exception {
        stubEmail(kind);
        stubList(account(ADA_ID, "ada@example.com"));
        Cookie session = logIn("ADMIN");
        mockMvc.perform(reset(session, "EMAIL")).andExpect(redirectedUrl(ADA_DETAIL));

        String first = detailOf(session);
        String second = detailOf(session);

        assertThat(first).containsPattern("<[^>]*role=\"status\"[^>]*>\\s*<p>" + message + "</p>");
        assertThat(second).doesNotContain(message);
    }

    // ---- link ----

    @Test
    @DisplayName("link: the page shows the link once, from the POST itself, never cached nor redirected")
    void linkPageShowsTheLinkOnce(CapturedOutput output) throws Exception {
        stubLink("PASSWORD_RESET");
        Cookie session = logIn("ADMIN");

        MvcResult result = mockMvc.perform(reset(session, "LINK").param("q", "ada"))
                .andExpect(status().isOk()).andReturn();

        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        assertThat(result.getResponse().getHeader("Pragma")).isEqualTo("no-cache");
        assertThat(result.getResponse().getRedirectedUrl()).isNull();
        assertThat(result.getFlashMap().isEmpty()).isTrue();
        String main = mainOf(result.getResponse().getContentAsString());
        assertThat(main)
                .containsPattern("<label[^>]*for=\"password-link\"[^>]*>Enlace de un solo uso</label>")
                .containsPattern("<input[^>]*id=\"password-link\"[^>]*readonly[^>]*value=\"" + LINK + "\"")
                .contains("ada@example.com")
                .contains("domingo 13 de diciembre a las 13:00")
                .contains("Sirve una sola vez")
                .contains("Entregalo solo a la persona dueña de la cuenta, por un canal que ella controle.")
                .containsPattern("<a[^>]*href=\"/gestion/usuarios/" + ADA_ID + "\\?q=ada\"[^>]*>Volver a la cuenta</a>")
                .contains("elige una contraseña nueva");
        WIRE_MOCK_SERVER.verify(1, postRequestedFor(urlEqualTo(RESET_API))
                .withRequestBody(equalToJson("{\"delivery\":\"LINK\"}")));
        // The link lives only in that response: not in the session, the next page or a log.
        stubList(account(ADA_ID, "ada@example.com"));
        assertThat(detailOf(session)).doesNotContain(SECRET);
        assertThat(listOf(session)).doesNotContain(SECRET);
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @Test
    @DisplayName("link for a pending account: the page says it activates the account")
    void activationLink() throws Exception {
        stubLink("ACTIVATION");

        String main = mainOf(mockMvc.perform(reset(logIn("ADMIN"), "LINK")).andReturn().getResponse()
                .getContentAsString());

        assertThat(main).contains("activa su cuenta (si la creó un administrador, también elige su contraseña)");
    }

    // ---- local validation ----

    @ParameterizedTest(name = "id {0}")
    @ValueSource(strings = {"not-a-uuid", "1", "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5g"})
    @DisplayName("an id that is not a UUID is an alert on the list, and the API is not asked")
    void malformedIdIsRefused(String id) throws Exception {
        stubList(account(ADA_ID, "ada@example.com"));
        Cookie session = logIn("ADMIN");

        mockMvc.perform(post(LIST + "/" + id + "/restablecer-contrasena").cookie(session).with(csrf())
                .param("delivery", "LINK")).andExpect(redirectedUrl(LIST));

        assertThat(listOf(session)).containsPattern(alertWith("Revisá los datos e intentá de nuevo."));
        verifyNoResetRequested();
    }

    @ParameterizedTest(name = "delivery [{0}]")
    @ValueSource(strings = {"SMS", "", "link"})
    @DisplayName("an unknown delivery is an alert on the detail page, and the API is not asked")
    void unknownDeliveryIsRefused(String delivery) throws Exception {
        stubList(account(ADA_ID, "ada@example.com"));
        Cookie session = logIn("ADMIN");

        mockMvc.perform(post(RESET_URL).cookie(session).with(csrf()).param("delivery", delivery))
                .andExpect(redirectedUrl(ADA_DETAIL));

        assertThat(detailOf(session)).containsPattern(alertWith("Revisá los datos e intentá de nuevo."));
        verifyNoResetRequested();
    }

    // ---- API failures ----

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
        "404, USER_NOT_FOUND, No encontramos esa cuenta.",
        "409, USER_IS_DEMO, Las cuentas de demostración no admiten restablecer la contraseña.",
        "409, USER_NOT_ELIGIBLE_FOR_PASSWORD_RESET, "
                + "'La cuenta está inactiva, suspendida o bloqueada: no se puede restablecer su contraseña.'",
        "400, INVALID_REQUEST, Revisá los datos e intentá de nuevo.",
        "403, ACCESS_DENIED, No pudimos restablecer la contraseña. Probá de nuevo en unos minutos.",
        "500, SOMETHING, No pudimos restablecer la contraseña. Probá de nuevo en unos minutos.",
        "409, SOMETHING_ELSE, No pudimos restablecer la contraseña. Probá de nuevo en unos minutos."})
    @DisplayName("each failure of the API is an alert on the detail page in its own words, with no API detail")
    void apiFailuresAreAlerts(int status, String code, String message, CapturedOutput output) throws Exception {
        stubProblem(status, code);
        stubList(account(ADA_ID, "ada@example.com"));
        ManagementUsersStubs.stubNoSubscriptions(WIRE_MOCK_SERVER);
        Cookie session = logIn("ADMIN");

        mockMvc.perform(reset(session, "LINK")).andExpect(redirectedUrl(ADA_DETAIL));

        String main = detailOf(session);
        assertThat(main).containsPattern(alertWith(message))
                .doesNotContain("secret-detail").doesNotContain("role=\"status\"");
        assertThat(output.getAll()).doesNotContain("secret-detail")
                .doesNotContain(TestAccessTokens.withRole("ADMIN"));
    }

    @Test
    @DisplayName("an API that does not answer in time is an alert on the detail page")
    void apiTimeoutIsAnAlert() throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.post(urlPathMatching(USERS_API + "/.*/password-reset")).willReturn(
                aResponse().withFault(com.github.tomakehurst.wiremock.http.Fault.CONNECTION_RESET_BY_PEER)));
        stubList(account(ADA_ID, "ada@example.com"));
        Cookie session = logIn("ADMIN");

        mockMvc.perform(reset(session, "EMAIL")).andExpect(redirectedUrl(ADA_DETAIL));

        assertThat(detailOf(session)).containsPattern(
                alertWith("No pudimos restablecer la contraseña. Probá de nuevo en unos minutos."));
    }
}
