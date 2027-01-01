package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.menta.bff.infrastructure.integration.HtmlSections.mainOf;
import static com.menta.bff.infrastructure.integration.ManagementUsersStubs.detail;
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
 * The «Suscripciones» section of the account detail and the administrator's subscription actions (#371): granting a
 * trial ({@code /gestion/usuarios/{id}/suscripciones/prueba}) and cancelling an active subscription
 * ({@code .../suscripciones/{subscriptionId}/anular}). Each case logs in for real against the stubbed Auth API; the
 * Billing API is stubbed on the same server.
 */
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Management user subscriptions Integration Tests")
class ManagementUserSubscriptionsIntegrationTest extends BaseIntegrationTest {

    private static final String ADA_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String SUB_ID = "7a1b2c3d-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String OLD_SUB_ID = "8a1b2c3d-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String PLAN_ID = "1b2c3d4e-1d2a-4e3b-9c4d-5b6f7c8e9f00";
    private static final String DETAIL = "/gestion/usuarios/" + ADA_ID;
    private static final String TRIAL = DETAIL + "/suscripciones/prueba";
    private static final String CANCEL = DETAIL + "/suscripciones/" + SUB_ID + "/anular";
    private static final String SUBSCRIPTIONS_API = "/api/v1/admin/billing/subscriptions";
    private static final String LIST_API = SUBSCRIPTIONS_API + "?userId=" + ADA_ID;
    private static final String TRIAL_API = SUBSCRIPTIONS_API + "/trial";
    private static final String CANCEL_API = SUBSCRIPTIONS_API + "/" + SUB_ID;
    private static final String REASON = "motivo-privado-del-admin";
    private static final String DAYS_MESSAGE = "La prueba puede durar entre 1 y 180 días.";

    private static final String ACTIVE_TRIAL = item(SUB_ID, "\"Plan Mensual\"", "TRIAL", "ACTIVE",
            "\"2026-12-01T12:00:00Z\"", "\"2026-12-08T12:00:00Z\"", true);
    private static final String CANCELLED_PAID = item(OLD_SUB_ID, "\"Plan <b>Anual</b>\"", "PAID", "CANCELLED",
            "\"2026-01-01T12:00:00Z\"", "\"2027-01-01T12:00:00Z\"", false);

    private static String item(String id, String planName, String type, String status, String start, String end,
            boolean cancellable) {
        return ("{\"subscriptionId\":\"%s\",\"planId\":\"%s\",\"planName\":%s,\"type\":\"%s\",\"status\":\"%s\","
                + "\"startDate\":%s,\"endDate\":%s,\"cancellable\":%s}")
                .formatted(id, PLAN_ID, planName, type, status, start, end, cancellable);
    }

    private Cookie logIn(String role) throws Exception {
        return ManagementUsersStubs.logInWith(WIRE_MOCK_SERVER, mockMvc, TestAccessTokens.withRole(role));
    }

    private static void stubAda() {
        stubDetail(WIRE_MOCK_SERVER, ADA_ID, detail(ADA_ID, "ada@example.com", "ACTIVE", false, false, ""));
    }

    private static void stubSubscriptions(String... items) {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo(LIST_API)).willReturn(aResponse().withStatus(200)
                .withHeader("Content-Type", "application/json").withBody("[" + String.join(",", items) + "]")));
    }

    private static void stubPlans() {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo("/api/v1/billing/plans")).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json")
                .withBody(("{\"plans\":[{\"id\":\"%s\",\"name\":\"Plan Mensual\",\"description\":\"Mes\","
                        + "\"price\":4999.00,\"currency\":\"ARS\",\"durationDays\":30,\"featured\":true,"
                        + "\"courses\":[]}]}").formatted(PLAN_ID))));
    }

    private static void stubTrial(int status, String body) {
        WIRE_MOCK_SERVER.stubFor(WireMock.post(urlEqualTo(TRIAL_API)).willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", status < 300 ? "application/json" : "application/problem+json")
                .withBody(body)));
    }

    private static void stubCancel(int status, String body) {
        WIRE_MOCK_SERVER.stubFor(WireMock.delete(urlEqualTo(CANCEL_API)).willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", status < 300 ? "application/json" : "application/problem+json")
                .withBody(body)));
    }

    private static String problem(int status, String code) {
        return ("{\"type\":\"https://menta.dance/problems/x\",\"status\":%d,\"detail\":\"secret-detail\","
                + "\"code\":\"%s\"}").formatted(status, code);
    }

    private static MockHttpServletRequestBuilder assign(Cookie session, String days) {
        return post(TRIAL).cookie(session).with(csrf()).param("planId", PLAN_ID).param("days", days)
                .param("reason", REASON);
    }

    private static MockHttpServletRequestBuilder cancel(Cookie session, String reason) {
        return post(CANCEL).cookie(session).with(csrf()).param("reason", reason);
    }

    private static void verifyNoTrial() {
        WIRE_MOCK_SERVER.verify(0, postRequestedFor(urlPathEqualTo(TRIAL_API)));
    }

    private static void verifyNoCancel() {
        WIRE_MOCK_SERVER.verify(0, deleteRequestedFor(urlPathEqualTo(CANCEL_API)));
    }

    private String mainOfGet(Cookie session, String url) throws Exception {
        return mainOf(mockMvc.perform(get(url).cookie(session)).andReturn().getResponse().getContentAsString());
    }

    // ---- access ----

    @ParameterizedTest(name = "{0} is refused")
    @ValueSource(strings = {"INSTRUCTOR", "RECEPTIONIST", "STUDENT"})
    @DisplayName("every other role gets a 403 on every new page and submission, and the Billing API is never asked")
    void otherRolesAreRefused(String role) throws Exception {
        stubAda();
        stubPlans();
        stubSubscriptions(ACTIVE_TRIAL);
        Cookie session = logIn(role);

        mockMvc.perform(get(TRIAL).cookie(session)).andExpect(status().isForbidden());
        mockMvc.perform(assign(session, "7")).andExpect(status().isForbidden());
        mockMvc.perform(get(CANCEL).cookie(session)).andExpect(status().isForbidden());
        mockMvc.perform(cancel(session, REASON)).andExpect(status().isForbidden());

        verifyNoTrial();
        verifyNoCancel();
        WIRE_MOCK_SERVER.verify(0, WireMock.getRequestedFor(urlPathEqualTo(SUBSCRIPTIONS_API)));
    }

    @Test
    @DisplayName("an anonymous visitor is sent to the login page")
    void anonymousGoesToLogin() throws Exception {
        mockMvc.perform(get(TRIAL)).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get(CANCEL)).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @DisplayName("a submission without the CSRF token is refused")
    void csrfIsRequired() throws Exception {
        Cookie session = logIn("ADMIN");

        mockMvc.perform(post(TRIAL).cookie(session).param("planId", PLAN_ID).param("days", "7")
                .param("reason", REASON)).andExpect(status().isForbidden());
        mockMvc.perform(post(CANCEL).cookie(session).param("reason", REASON)).andExpect(status().isForbidden());

        verifyNoTrial();
        verifyNoCancel();
    }

    // ---- the section on the detail page ----

    @Test
    @DisplayName("the detail lists the subscriptions with plan, type, status and days, and «Anular» on the active")
    void detailListsTheSubscriptions() throws Exception {
        stubAda();
        stubSubscriptions(ACTIVE_TRIAL, CANCELLED_PAID);
        Cookie session = logIn("ADMIN");

        String main = mainOfGet(session, DETAIL + "?filterRole=STUDENT&q=ada&page=1");

        int start = main.indexOf("aria-labelledby=\"subscriptions-heading\"");
        String section = main.substring(start, main.indexOf("</section>", start));
        assertThat(section).contains("<h2 id=\"subscriptions-heading\">Suscripciones</h2>");
        assertThat(section).contains("<caption")
                .contains("<th scope=\"col\" class=\"p-3 font-semibold\">Plan</th>");
        assertThat(section).contains("Plan Mensual").contains("Prueba").contains("Activa").contains("badge-success");
        assertThat(section).contains("<time datetime=\"2026-12-01\">1 de diciembre de 2026</time>")
                .contains("<time datetime=\"2026-12-08\">8 de diciembre de 2026</time>");
        assertThat(section).contains("Paga").contains("Cancelada").contains("Plan &lt;b&gt;Anual&lt;/b&gt;")
                .doesNotContain("<b>Anual</b>");
        assertThat(section).containsPattern("<a href=\"" + CANCEL + "\\?filterRole=STUDENT&amp;q=ada&amp;page=1\""
                + "[^>]*aria-label=\"Anular la suscripción Plan Mensual\"[^>]*>Anular</a>");
        assertThat(section).doesNotContain("/suscripciones/" + OLD_SUB_ID + "/anular");
        // An active subscription blocks a new trial: the page explains it instead of offering the button.
        assertThat(section).doesNotContain("Asignar suscripción de prueba</a>")
                .contains("podés asignarle una prueba cuando venza o la anules");
        WIRE_MOCK_SERVER.verify(WireMock.getRequestedFor(urlPathEqualTo(SUBSCRIPTIONS_API))
                .withQueryParam("userId", equalTo(ADA_ID))
                .withHeader("Authorization", equalTo("Bearer " + TestAccessTokens.withRole("ADMIN"))));
    }

    @Test
    @DisplayName("without a subscription in force the detail offers «Asignar suscripción de prueba»")
    void detailOffersTheTrial() throws Exception {
        stubAda();
        stubSubscriptions(CANCELLED_PAID);

        String main = mainOfGet(logIn("ADMIN"), DETAIL);

        assertThat(main).containsPattern("<a href=\"" + TRIAL + "\"[^>]*>Asignar suscripción de prueba</a>");
    }

    @Test
    @DisplayName("an account without subscriptions says so")
    void detailWithoutSubscriptions() throws Exception {
        stubAda();
        stubSubscriptions();

        String main = mainOfGet(logIn("ADMIN"), DETAIL);

        assertThat(main).contains("Todavía no tiene suscripciones.").contains("Asignar suscripción de prueba");
    }

    @Test
    @DisplayName("when the subscriptions cannot be read the rest of the detail renders, with a notice and no list")
    void detailWhenBillingFails() throws Exception {
        stubAda();
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo(LIST_API)).willReturn(aResponse().withStatus(503)));

        MockHttpServletResponse response = mockMvc.perform(get(DETAIL).cookie(logIn("ADMIN"))).andReturn()
                .getResponse();

        assertThat(response.getStatus()).isEqualTo(200);
        String main = mainOf(response.getContentAsString());
        assertThat(main).contains("Datos de la cuenta").contains("Historial de la cuenta");
        assertThat(main).containsPattern("<[^>]*role=\"status\"[^>]*>\\s*<p>No pudimos cargar las suscripciones.");
        assertThat(main).doesNotContain("Todavía no tiene suscripciones.");
    }

    // ---- granting a trial ----

    @Test
    @DisplayName("the trial form offers the current plans, the duration with its maximum, and a reason, accessibly")
    void trialForm() throws Exception {
        stubAda();
        stubPlans();

        MvcResult result = mockMvc.perform(get(TRIAL + "?filterRole=ADMIN&q=ada&page=2").cookie(logIn("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();

        String main = mainOf(result.getResponse().getContentAsString());
        assertThat(main).contains("Asignar suscripción de prueba").contains("ada@example.com");
        assertThat(main).containsPattern("<label[^>]*for=\"planId\"[^>]*>Plan</label>")
                .containsPattern("<option value=\"" + PLAN_ID + "\"[^>]*>Plan Mensual</option>");
        assertThat(main).containsPattern("<label[^>]*for=\"days\"[^>]*>Duración \\(días\\)</label>")
                .contains("Entre 1 y 180 días.")
                .contains("Si hace falta más tiempo, podés asignar otra prueba cuando esta venza o la anules.");
        assertThat(main).containsPattern("<label[^>]*for=\"reason\"[^>]*>Motivo</label>")
                .contains("maxlength=\"500\"");
        assertThat(main).contains("action=\"" + TRIAL + "\"").contains("name=\"_csrf\"");
        assertThat(main).contains("name=\"filterRole\" value=\"ADMIN\"").contains("name=\"q\" value=\"ada\"");
        assertThat(main).containsPattern(
                "<a href=\"" + DETAIL + "\\?filterRole=ADMIN&amp;q=ada&amp;page=2\">Volver al detalle</a>");
    }

    @Test
    @DisplayName("without the plan catalog the form says so and cannot be sent")
    void trialFormWithoutPlans() throws Exception {
        stubAda();
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo("/api/v1/billing/plans")).willReturn(aResponse()
                .withStatus(503)));

        String main = mainOfGet(logIn("ADMIN"), TRIAL);

        assertThat(main).contains("No pudimos cargar los planes").doesNotContain("<form")
                .doesNotContain("Asignar prueba</button>");
    }

    @Test
    @DisplayName("an account the Auth API does not know is a 404 notice")
    void trialFormForAnUnknownAccount() throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo("/api/v1/admin/users/" + ADA_ID)).willReturn(aResponse()
                .withStatus(404).withHeader("Content-Type", "application/problem+json")
                .withBody("{\"code\":\"USER_NOT_FOUND\"}")));

        MockHttpServletResponse response = mockMvc.perform(get(TRIAL).cookie(logIn("ADMIN"))).andReturn()
                .getResponse();

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).contains("No encontramos esa cuenta.");
    }

    @Test
    @DisplayName("grants the trial with the token and the typed values, then shows a one-time confirmation")
    void assignsTheTrial(CapturedOutput output) throws Exception {
        stubAda();
        stubTrial(201, ("{\"subscriptionId\":\"%s\",\"userId\":\"%s\",\"planId\":\"%s\",\"type\":\"TRIAL\","
                + "\"status\":\"ACTIVE\",\"startDate\":\"2026-12-01T12:00:00Z\",\"endDate\":\"2026-12-31T12:00:00Z\","
                + "\"days\":30}").formatted(SUB_ID, ADA_ID, PLAN_ID));
        stubSubscriptions(ACTIVE_TRIAL);
        Cookie session = logIn("ADMIN");

        MvcResult result = mockMvc.perform(assign(session, " 30 ").param("filterRole", "ADMIN"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(DETAIL + "?filterRole=ADMIN"))
                .andReturn();

        WIRE_MOCK_SERVER.verify(1, postRequestedFor(urlEqualTo(TRIAL_API))
                .withHeader("Authorization", equalTo("Bearer " + TestAccessTokens.withRole("ADMIN")))
                .withRequestBody(equalToJson(("{\"userId\":\"%s\",\"planId\":\"%s\",\"reason\":\"%s\",\"days\":30}")
                        .formatted(ADA_ID, PLAN_ID, REASON))));
        assertThat(result.getFlashMap().get("subscriptionSaved"))
                .isEqualTo("Asignamos una suscripción de prueba hasta el 31 de diciembre de 2026.");
        String first = mainOfGet(session, DETAIL + "?filterRole=ADMIN");
        String second = mainOfGet(session, DETAIL + "?filterRole=ADMIN");
        assertThat(first).containsPattern("<[^>]*role=\"status\"[^>]*>\\s*<p>Asignamos una suscripción de prueba");
        assertThat(second).doesNotContain("Asignamos una suscripción");
        assertThat(output.getAll()).doesNotContain(REASON).doesNotContain(TestAccessTokens.withRole("ADMIN"));
    }

    @ParameterizedTest(name = "days [{0}]")
    @ValueSource(strings = {"0", "181", "abc", ""})
    @DisplayName("a duration outside 1 to 180 comes back with the message next to the field, and no call")
    void invalidDuration(String days) throws Exception {
        stubAda();
        stubPlans();

        MockHttpServletResponse response = mockMvc.perform(assign(logIn("ADMIN"), days)).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(400);
        String main = mainOf(response.getContentAsString());
        assertThat(main).contains("data-error-summary").contains(DAYS_MESSAGE).contains("class=\"field-error\"")
                .containsPattern("<input[^>]*id=\"days\"[^>]*aria-invalid=\"true\"");
        verifyNoTrial();
    }

    @ParameterizedTest(name = "days [{0}]")
    @ValueSource(strings = {"1", "180"})
    @DisplayName("the bounds of the duration reach the API")
    void durationBounds(String days) throws Exception {
        stubAda();
        stubTrial(201, "{\"endDate\":\"2026-12-31T12:00:00Z\"}");

        mockMvc.perform(assign(logIn("ADMIN"), days)).andExpect(status().is3xxRedirection());

        WIRE_MOCK_SERVER.verify(1, postRequestedFor(urlEqualTo(TRIAL_API))
                .withRequestBody(equalToJson("{\"days\":" + days + "}", true, true)));
    }

    @Test
    @DisplayName("a missing plan and reason come back with their errors, and no call")
    void missingFields() throws Exception {
        stubAda();
        stubPlans();

        MockHttpServletResponse response = mockMvc.perform(post(TRIAL).cookie(logIn("ADMIN")).with(csrf())
                .param("days", "7")).andReturn().getResponse();

        String main = mainOf(response.getContentAsString());
        assertThat(main).contains("Hay 2 errores en el formulario").contains("Elegí un plan")
                .contains("Ingresá el motivo");
        verifyNoTrial();
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
        "409, SUBSCRIPTION_ALREADY_ACTIVE, 409, La cuenta ya tiene una suscripción vigente.",
        "409, SUBSCRIPTION_CONFLICT, 409, Las suscripciones de la cuenta cambiaron",
        "422, PLAN_NOT_AVAILABLE, 422, El plan elegido ya no está disponible.",
        "422, TRIAL_DURATION_EXCEEDED, 422, La prueba puede durar entre 1 y 180 días.",
        "400, INVALID_REQUEST, 400, Revisá los datos e intentá de nuevo.",
        "500, INTERNAL, 503, No pudimos asignar la suscripción."
    })
    @DisplayName("each refusal of the API comes back to the form in Spanish, with nothing from the API")
    void assignRefusals(int apiStatus, String code, int status, String message) throws Exception {
        stubAda();
        stubPlans();
        stubTrial(apiStatus, problem(apiStatus, code));

        MockHttpServletResponse response = mockMvc.perform(assign(logIn("ADMIN"), "7")).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(status);
        String main = mainOf(response.getContentAsString());
        assertThat(main).contains(message).doesNotContain("secret-detail").doesNotContain(code);
        assertThat(main).contains(REASON);
    }

    @Test
    @DisplayName("an account the Billing API does not know is a 404 notice")
    void assignToAnUnknownUser() throws Exception {
        stubTrial(404, problem(404, "USER_NOT_FOUND"));

        MockHttpServletResponse response = mockMvc.perform(assign(logIn("ADMIN"), "7")).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).contains("No encontramos esa cuenta.");
    }

    // ---- cancelling ----

    @Test
    @DisplayName("the confirmation names the plan, the period and what cancelling does, and asks for a reason")
    void cancelConfirmation() throws Exception {
        stubSubscriptions(ACTIVE_TRIAL, CANCELLED_PAID);

        MvcResult result = mockMvc.perform(get(CANCEL + "?q=ada").cookie(logIn("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();

        String main = mainOf(result.getResponse().getContentAsString());
        assertThat(main).contains("Anular suscripción").contains("Plan Mensual").contains("Prueba")
                .contains("1 de diciembre de 2026").contains("8 de diciembre de 2026");
        assertThat(main).contains("La persona conserva el acceso a los cursos hasta el 8 de diciembre de 2026");
        assertThat(main).containsPattern("<label[^>]*for=\"reason\"[^>]*>Motivo de la anulación</label>");
        assertThat(main).contains("action=\"" + CANCEL + "\"").contains("name=\"q\" value=\"ada\"");
    }

    @Test
    @DisplayName("a subscription that is no longer active goes back to the detail with a clear notice")
    void cancelConfirmationOfAnInactiveSubscription() throws Exception {
        stubSubscriptions(item(SUB_ID, "\"Plan\"", "TRIAL", "EXPIRED", "\"2026-11-01T12:00:00Z\"",
                "\"2026-11-08T12:00:00Z\"", false));

        MvcResult result = mockMvc.perform(get(CANCEL).cookie(logIn("ADMIN")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(DETAIL))
                .andReturn();

        assertThat(result.getFlashMap().get("subscriptionError"))
                .isEqualTo("Esa suscripción ya no está activa, así que no se puede anular.");
    }

    @Test
    @DisplayName("a subscription the account does not have, or ids that are not UUIDs, are a 404 notice")
    void cancelConfirmationNotFound() throws Exception {
        stubSubscriptions(CANCELLED_PAID);
        Cookie session = logIn("ADMIN");

        MockHttpServletResponse response = mockMvc.perform(get(CANCEL).cookie(session)).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).contains("No encontramos esa suscripción en la cuenta.");

        assertThat(mockMvc.perform(get(DETAIL + "/suscripciones/not-a-uuid/anular").cookie(session)).andReturn()
                .getResponse().getStatus()).isEqualTo(404);
    }

    @Test
    @DisplayName("cancels with the token and the reason, then shows until when the access lasts")
    void cancels(CapturedOutput output) throws Exception {
        stubSubscriptions(ACTIVE_TRIAL);
        stubCancel(200, ("{\"subscriptionId\":\"%s\",\"status\":\"CANCELLED\","
                + "\"accessEndsAt\":\"2026-12-08T12:00:00Z\",\"cancellationPolicy\":\"Política\"}").formatted(SUB_ID));
        Cookie session = logIn("ADMIN");

        MvcResult result = mockMvc.perform(cancel(session, "  " + REASON + " "))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(DETAIL))
                .andReturn();

        WIRE_MOCK_SERVER.verify(1, deleteRequestedFor(urlEqualTo(CANCEL_API))
                .withHeader("Authorization", equalTo("Bearer " + TestAccessTokens.withRole("ADMIN")))
                .withRequestBody(equalToJson("{\"reason\":\"" + REASON + "\"}")));
        assertThat(result.getFlashMap().get("subscriptionSaved"))
                .isEqualTo("Anulamos la suscripción. La persona conserva el acceso hasta el 8 de diciembre de 2026.");
        assertThat(output.getAll()).doesNotContain(REASON);
    }

    @Test
    @DisplayName("a blank reason comes back to the confirmation with the error, and no call")
    void cancelWithoutReason() throws Exception {
        stubSubscriptions(ACTIVE_TRIAL);

        MockHttpServletResponse response = mockMvc.perform(cancel(logIn("ADMIN"), "   ")).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(mainOf(response.getContentAsString())).contains("data-error-summary")
                .contains("Ingresá el motivo de la anulación");
        verifyNoCancel();
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
        "404, SUBSCRIPTION_NOT_FOUND, subscriptionError, Esa suscripción ya no está activa",
        "409, SUBSCRIPTION_CONFLICT, subscriptionError, La suscripción cambió mientras la anulábamos."
    })
    @DisplayName("an already cancelled or concurrently changed subscription goes back to the detail with a notice")
    void cancelRefusals(int apiStatus, String code, String flash, String message) throws Exception {
        stubSubscriptions(ACTIVE_TRIAL);
        stubCancel(apiStatus, problem(apiStatus, code));

        MvcResult result = mockMvc.perform(cancel(logIn("ADMIN"), REASON))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(DETAIL))
                .andReturn();

        assertThat((String) result.getFlashMap().get(flash)).startsWith(message);
    }

    @Test
    @DisplayName("a subscription that is already not active is not sent to the API")
    void cancelOfAnInactiveSubscription() throws Exception {
        stubSubscriptions(item(SUB_ID, "\"Plan\"", "TRIAL", "CANCELLED", "\"2026-11-01T12:00:00Z\"",
                "\"2026-11-08T12:00:00Z\"", false));

        MvcResult result = mockMvc.perform(cancel(logIn("ADMIN"), REASON))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        assertThat(result.getFlashMap().get("subscriptionError"))
                .isEqualTo("Esa suscripción ya no está activa, así que no se puede anular.");
        verifyNoCancel();
    }

    @Test
    @DisplayName("an outage while cancelling comes back to the confirmation with a notice")
    void cancelOutage() throws Exception {
        stubSubscriptions(ACTIVE_TRIAL);
        stubCancel(500, problem(500, "INTERNAL"));

        MockHttpServletResponse response = mockMvc.perform(cancel(logIn("ADMIN"), REASON)).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(mainOf(response.getContentAsString())).contains("No pudimos anular la suscripción.")
                .doesNotContain("secret-detail");
    }
}
