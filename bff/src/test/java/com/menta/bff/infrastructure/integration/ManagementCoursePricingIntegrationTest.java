package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The pricing screen of a physical course (#369): who may open it, what it shows (the published price, or that
 * there is none), what the form sends to the Billing API (always ARS), and how each answer and each API error
 * code comes back, without ever showing the API's body. Each case logs in for real against the stubbed Auth API
 * and reuses the session cookie.
 */
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Management course pricing Integration Tests")
class ManagementCoursePricingIntegrationTest extends BaseIntegrationTest {

    private static final String COURSE_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String OTHER_COURSE_ID = "7a1b2c3d-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String ADA_ID = "0a1b2c3d-1d2a-4e3b-9c4d-5b6f7c8e9f00";
    private static final String BASE = "/gestion/cursos-presenciales";
    private static final String PRICE = BASE + "/" + COURSE_ID + "/precio";
    private static final String COURSES_API = "/api/v1/admin/physical/courses";
    private static final String PRICING_API = "/api/v1/billing/physical/courses/" + COURSE_ID + "/pricing";
    private static final String NO_STORE = "no-store";
    private static final String ALERT_STATUS = "<[^>]*role=\"status\"[^>]*>\\s*<p>";
    private static final String ALERT_ERROR = "<[^>]*role=\"alert\"[^>]*>\\s*<p>";

    private static final String SALSA = ("{\"courseId\":\"%s\",\"title\":\"Salsa\",\"description\":\"Nivel inicial\","
            + "\"professorId\":\"%s\",\"professorName\":\"Ada Lovelace\",\"dayOfWeek\":\"WEDNESDAY\","
            + "\"startTime\":\"01:00:00\",\"durationMinutes\":60,\"level\":\"BEGINNER\",\"capacity\":15,"
            + "\"status\":\"ACTIVE\"}").formatted(COURSE_ID, ADA_ID);

    /** Published on 2026-11-18T01:00Z, which is Tuesday 17 at 22:00 in Buenos Aires. */
    private static final String PRICING = ("{\"courseId\":\"%s\",\"monthlyPrice\":25000.50,\"currency\":\"ARS\","
            + "\"individualSurchargePercent\":20.00,\"version\":3,\"updatedAt\":\"2026-11-18T01:00:00Z\"}")
            .formatted(COURSE_ID);

    private Cookie logInWith(String accessToken) throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.post(urlEqualTo("/api/v1/auth/login")).willReturn(aResponse()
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

    private Cookie logIn(String role) throws Exception {
        return logInWith(TestAccessTokens.withRole(role));
    }

    private static void stubCourse() {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlPathEqualTo(COURSES_API)).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("{\"courses\":[%s]}".formatted(SALSA))));
    }

    private static void stubPricing() {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlPathEqualTo(PRICING_API)).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json").withBody(PRICING)));
    }

    private static void stubProblem(String method, String path, int status, String code) {
        WIRE_MOCK_SERVER.stubFor(WireMock.request(method, urlPathEqualTo(path)).willReturn(aResponse()
                .withStatus(status).withHeader("Content-Type", "application/problem+json")
                .withBody(("{\"type\":\"https://menta.dance/problems/x\",\"status\":%d,\"detail\":\"secret-detail\","
                        + "\"code\":\"%s\"}").formatted(status, code))));
    }

    private static void stubPublished() {
        WIRE_MOCK_SERVER.stubFor(WireMock.put(urlPathEqualTo(PRICING_API)).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json").withBody(PRICING)));
    }

    /** Both reads that draw the page: the course and its price. */
    private static void stubPage() {
        stubCourse();
        stubPricing();
    }

    private static MockHttpServletRequestBuilder submit(
            MockHttpServletRequestBuilder request, Cookie session, String... namesAndValues) {
        request.cookie(session).with(csrf());
        for (int i = 0; i < namesAndValues.length; i += 2) {
            request.param(namesAndValues[i], namesAndValues[i + 1]);
        }
        return request;
    }

    private static String[] validForm() {
        return new String[] {"monthlyPrice", "30000,50", "individualSurchargePercent", "25", "reason", "Ajuste"};
    }

    private String mainOfGet(String url, Cookie session) throws Exception {
        return mainOf(mockMvc.perform(get(url).cookie(session)).andReturn().getResponse().getContentAsString());
    }

    // ---- access ----

    @ParameterizedTest(name = "{0} opens the pricing")
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR"})
    @DisplayName("an administrator and an instructor open the pricing page, which is never cached, and both APIs "
            + "are asked with their token")
    void adminAndInstructorOpenThePage(String role) throws Exception {
        stubPage();

        MvcResult result = mockMvc.perform(get(PRICE).cookie(logIn(role))).andExpect(status().isOk()).andReturn();

        assertThat(result.getResponse().getHeader("Cache-Control")).contains(NO_STORE);
        String bearer = "Bearer " + TestAccessTokens.withRole(role);
        WIRE_MOCK_SERVER.verify(getRequestedFor(urlPathEqualTo(COURSES_API)).withHeader("Authorization",
                equalTo(bearer)));
        WIRE_MOCK_SERVER.verify(getRequestedFor(urlPathEqualTo(PRICING_API)).withHeader("Authorization",
                equalTo(bearer)));
    }

    @ParameterizedTest(name = "{0} is refused")
    @ValueSource(strings = {"RECEPTIONIST", "STUDENT"})
    @DisplayName("every other role gets a 403 on both routes, and no API is ever asked")
    void otherRolesAreRefused(String role) throws Exception {
        Cookie session = logIn(role);

        mockMvc.perform(get(PRICE).cookie(session)).andExpect(status().isForbidden());
        mockMvc.perform(submit(post(PRICE), session, validForm())).andExpect(status().isForbidden());

        WIRE_MOCK_SERVER.verify(0, anyRequestedFor(urlPathEqualTo(PRICING_API)));
        WIRE_MOCK_SERVER.verify(0, anyRequestedFor(urlPathEqualTo(COURSES_API)));
    }

    @Test
    @DisplayName("an anonymous visitor is sent to the login page")
    void anonymousGoesToLogin() throws Exception {
        mockMvc.perform(get(PRICE)).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(post(PRICE).with(csrf())).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @DisplayName("a submission without a CSRF token is refused, and the API is not asked")
    void submissionsNeedCsrf() throws Exception {
        stubPage();
        stubPublished();
        Cookie session = logIn("ADMIN");

        mockMvc.perform(post(PRICE).cookie(session).param("monthlyPrice", "30000")
                        .param("individualSurchargePercent", "25").param("reason", "Ajuste"))
                .andExpect(status().isForbidden());

        WIRE_MOCK_SERVER.verify(0, putRequestedFor(urlPathEqualTo(PRICING_API)));
    }

    // ---- read ----

    @Test
    @DisplayName("shows the course, the published price and its version, and a form prefilled with it and with "
            + "no currency to choose")
    void rendersThePublishedPrice() throws Exception {
        stubPage();

        MvcResult result = mockMvc.perform(get(PRICE).cookie(logIn("ADMIN"))).andReturn();
        String html = result.getResponse().getContentAsString();
        String main = mainOf(html);

        assertThat(html).contains("<title>Precio del curso - Menta Dance</title>");
        assertThat(main).containsPattern("<h1[^>]*>\\s*Precio de <span>Salsa</span>\\s*</h1>")
                .containsPattern("<a[^>]*aria-current=\"page\"[^>]*>\\s*Cursos presenciales\\s*</a>")
                .containsPattern("<a href=\"/gestion/cursos-presenciales\">Volver a los cursos</a>")
                .contains("Martes 22:00").contains("Ada Lovelace")
                .contains("25.000,50").contains("20 %").contains("Pesos argentinos (ARS)")
                .containsPattern("<dt[^>]*>Versión</dt>\\s*<dd[^>]*>3</dd>")
                .contains("martes 17 de noviembre a las 22:00")
                .doesNotContain("Todavía no hay un precio publicado")
                .containsPattern("<form[^>]*action=\"/gestion/cursos-presenciales/" + COURSE_ID
                        + "/precio\"[^>]*method=\"post\"")
                .contains("name=\"_csrf\"")
                .containsPattern("<label[^>]*for=\"monthlyPrice\"[^>]*>Precio mensual \\(ARS\\)</label>")
                .containsPattern("<input[^>]*id=\"monthlyPrice\"[^>]*value=\"25000.50\"")
                .containsPattern("<label[^>]*for=\"individualSurchargePercent\"[^>]*>Recargo por clase individual "
                        + "\\(%\\)</label>")
                .containsPattern("<input[^>]*id=\"individualSurchargePercent\"[^>]*value=\"20\"")
                .containsPattern("<label[^>]*for=\"reason\"[^>]*>Motivo del cambio</label>")
                .containsPattern("<textarea[^>]*id=\"reason\"[^>]*></textarea>")
                .doesNotContain("name=\"currency\"").doesNotContain("<select")
                .doesNotContain("role=\"alert\"");
    }

    @Test
    @DisplayName("a course with no published price says so, and offers the same form, empty, to publish the first")
    void rendersTheEmptyState() throws Exception {
        stubCourse();
        stubProblem("GET", PRICING_API, 404, "PHYSICAL_COURSE_PRICING_NOT_FOUND");

        MvcResult result = mockMvc.perform(get(PRICE).cookie(logIn("INSTRUCTOR"))).andReturn();
        String main = mainOf(result.getResponse().getContentAsString());

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(main).containsPattern(ALERT_STATUS + "Todavía no hay un precio publicado")
                .containsPattern("<h1[^>]*>\\s*Precio de <span>Salsa</span>\\s*</h1>")
                .containsPattern("<input[^>]*id=\"monthlyPrice\"(?![^>]*value=\"[^\"]+\")[^>]*>")
                .containsPattern("<input[^>]*id=\"individualSurchargePercent\"(?![^>]*value=\"[^\"]+\")[^>]*>")
                .doesNotContain("Versión").doesNotContain("role=\"alert\"");
    }

    @Test
    @DisplayName("the name of the course is escaped")
    void escapesTheTitle() throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlPathEqualTo(COURSES_API)).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("{\"courses\":[%s]}".formatted(SALSA.replace("Salsa", "<script>alert(1)</script>")))));
        stubPricing();

        String main = mainOfGet(PRICE, logIn("ADMIN"));

        assertThat(main).doesNotContain("<script>alert(1)</script>").contains("&lt;script&gt;alert(1)&lt;/script&gt;");
    }

    @Test
    @DisplayName("a course the instructor does not manage is a 404 notice, and its price is never asked for")
    void foreignCourseIsNotFound() throws Exception {
        stubCourse();
        stubPricing();

        MvcResult result = mockMvc.perform(get(BASE + "/" + OTHER_COURSE_ID + "/precio")
                .cookie(logIn("INSTRUCTOR"))).andReturn();
        String main = mainOf(result.getResponse().getContentAsString());

        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        assertThat(main).contains("No encontramos ese curso.").doesNotContain("<form");
        WIRE_MOCK_SERVER.verify(0, anyRequestedFor(urlPathEqualTo(PRICING_API)));
    }

    @Test
    @DisplayName("an id that is not a UUID is a 404 notice, without asking any API")
    void invalidIdIsNotFound() throws Exception {
        MvcResult result = mockMvc.perform(get(BASE + "/xyz/precio").cookie(logIn("ADMIN"))).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        assertThat(mainOf(result.getResponse().getContentAsString())).contains("No encontramos ese curso.");
        WIRE_MOCK_SERVER.verify(0, anyRequestedFor(urlPathEqualTo(COURSES_API)));
    }

    @Test
    @DisplayName("a course the Physical API says is not the instructor's gets the 403 notice")
    void courseNotOwned() throws Exception {
        stubProblem("GET", COURSES_API, 403, "COURSE_NOT_OWNED");

        MvcResult result = mockMvc.perform(get(PRICE).cookie(logIn("INSTRUCTOR"))).andReturn();
        String main = mainOf(result.getResponse().getContentAsString());

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        assertThat(main).contains("Sin permiso").contains("No tenés permiso para gestionar el precio de este curso.")
                .doesNotContain("<form").doesNotContain("secret-detail");
    }

    @Test
    @DisplayName("the Billing API saying the course does not exist is a 404 notice")
    void pricingCourseNotFound() throws Exception {
        stubCourse();
        stubProblem("GET", PRICING_API, 404, "PHYSICAL_COURSE_NOT_FOUND");

        MvcResult result = mockMvc.perform(get(PRICE).cookie(logIn("ADMIN"))).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        assertThat(mainOf(result.getResponse().getContentAsString())).contains("No encontramos ese curso.");
    }

    @ParameterizedTest(name = "Billing API status {0}")
    @ValueSource(ints = {401, 429, 500, 503})
    @DisplayName("a failing Billing API is a 503 with the page's own notice and no API detail")
    void pricingUnavailable(int apiStatus, CapturedOutput output) throws Exception {
        stubCourse();
        stubProblem("GET", PRICING_API, apiStatus, "SOMETHING_ELSE");

        MvcResult result = mockMvc.perform(get(PRICE).cookie(logIn("ADMIN"))).andReturn();
        String main = mainOf(result.getResponse().getContentAsString());

        assertThat(result.getResponse().getStatus()).isEqualTo(503);
        assertThat(result.getResponse().getHeader("Cache-Control")).contains(NO_STORE);
        assertThat(main).contains("No pudimos cargar el precio del curso en este momento. "
                        + "Intentá nuevamente en unos minutos.")
                .doesNotContain("<form").doesNotContain("secret-detail").doesNotContain("SOMETHING_ELSE");
        assertThat(output.getAll()).doesNotContain("secret-detail").doesNotContain(TestAccessTokens.withRole("ADMIN"));
    }

    @Test
    @DisplayName("a failing Physical API is a 503 notice too")
    void coursesUnavailable() throws Exception {
        stubProblem("GET", COURSES_API, 503, "SOMETHING_ELSE");

        MvcResult result = mockMvc.perform(get(PRICE).cookie(logIn("ADMIN"))).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(503);
        assertThat(mainOf(result.getResponse().getContentAsString())).contains("No pudimos cargar el precio");
        WIRE_MOCK_SERVER.verify(0, anyRequestedFor(urlPathEqualTo(PRICING_API)));
    }

    // ---- publish ----

    @Test
    @DisplayName("publishes the price in ARS with the comma read as a decimal point and the reason trimmed, and "
            + "redirects to the page with nothing but the course in the URL")
    void publishes() throws Exception {
        stubPage();
        stubPublished();

        MvcResult result = mockMvc.perform(submit(post(PRICE), logIn("ADMIN"), "monthlyPrice", " 30000,50 ",
                        "individualSurchargePercent", "25", "reason", "  Ajuste de diciembre "))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl(PRICE)).andReturn();

        assertThat(result.getResponse().getHeader("Cache-Control")).contains(NO_STORE);
        WIRE_MOCK_SERVER.verify(1, putRequestedFor(urlPathEqualTo(PRICING_API))
                .withHeader("Authorization", equalTo("Bearer " + TestAccessTokens.withRole("ADMIN")))
                .withRequestBody(equalToJson("{\"monthlyPrice\":30000.50,\"currency\":\"ARS\","
                        + "\"individualSurchargePercent\":25,\"reason\":\"Ajuste de diciembre\"}")));
    }

    @Test
    @DisplayName("a price of zero and a decimal surcharge go through")
    void publishesZeroAndDecimals() throws Exception {
        stubPage();
        stubPublished();

        mockMvc.perform(submit(post(PRICE), logIn("INSTRUCTOR"), "monthlyPrice", "0",
                        "individualSurchargePercent", "12.5", "reason", "Clase de prueba"))
                .andExpect(status().is3xxRedirection());

        WIRE_MOCK_SERVER.verify(1, putRequestedFor(urlPathEqualTo(PRICING_API)).withRequestBody(equalToJson(
                "{\"monthlyPrice\":0,\"currency\":\"ARS\",\"individualSurchargePercent\":12.5,"
                        + "\"reason\":\"Clase de prueba\"}")));
    }

    @Test
    @DisplayName("the page confirms the publication once, in a status region")
    void confirmationShownOnce() throws Exception {
        stubPage();
        stubPublished();
        Cookie session = logIn("ADMIN");
        mockMvc.perform(submit(post(PRICE), session, validForm()));

        String first = mainOfGet(PRICE, session);
        String second = mainOfGet(PRICE, session);

        assertThat(first).containsPattern(ALERT_STATUS + "Guardamos el precio del curso.</p>");
        assertThat(second).doesNotContain("Guardamos el precio del curso");
    }

    @Test
    @DisplayName("invalid fields re-render the form with a Spanish message next to each one, what was typed and "
            + "the current price, without calling the API")
    void validationErrors() throws Exception {
        stubPage();
        stubPublished();

        MvcResult result = mockMvc.perform(submit(post(PRICE), logIn("ADMIN"), "monthlyPrice", "mil",
                "individualSurchargePercent", "0", "reason", "   ")).andReturn();
        String main = mainOf(result.getResponse().getContentAsString());

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(main).contains("data-error-summary").contains("Hay 3 errores en el formulario")
                .containsPattern("<a href=\"#monthlyPrice\">Ingresá un precio mensual de cero o más, con hasta dos "
                        + "decimales</a>")
                .containsPattern("<a href=\"#individualSurchargePercent\">El recargo por clase individual debe ser "
                        + "mayor a cero</a>")
                .containsPattern("<a href=\"#reason\">Ingresá el motivo del cambio</a>")
                .containsPattern("<p class=\"field-error\">Ingresá un precio mensual de cero o más, con hasta dos "
                        + "decimales</p>")
                .containsPattern("<input[^>]*id=\"monthlyPrice\"[^>]*value=\"mil\"")
                .containsPattern("<input[^>]*id=\"individualSurchargePercent\"[^>]*value=\"0\"")
                .contains("Precio de <span>Salsa</span>").contains("25.000,50");
        WIRE_MOCK_SERVER.verify(0, putRequestedFor(urlPathEqualTo(PRICING_API)));
    }

    @Test
    @DisplayName("empty fields ask for each value, and an over-long reason is refused")
    void requiredFields() throws Exception {
        stubPage();
        Cookie session = logIn("ADMIN");

        String empty = mainOf(mockMvc.perform(submit(post(PRICE), session, "monthlyPrice", "",
                "individualSurchargePercent", "", "reason", "")).andReturn().getResponse().getContentAsString());
        String tooLong = mainOf(mockMvc.perform(submit(post(PRICE), session, "monthlyPrice", "10",
                "individualSurchargePercent", "10", "reason", "x".repeat(501))).andReturn().getResponse()
                .getContentAsString());

        assertThat(empty).contains("Hay 3 errores en el formulario").contains("Ingresá el precio mensual")
                .contains("Ingresá el recargo por clase individual").contains("Ingresá el motivo del cambio");
        assertThat(tooLong).contains("Hay 1 error en el formulario")
                .contains("El motivo no puede superar los 500 caracteres");
        WIRE_MOCK_SERVER.verify(0, putRequestedFor(urlPathEqualTo(PRICING_API)));
    }

    @Test
    @DisplayName("a negative price, too many decimals and a surcharge over 999.99 are refused before the API")
    void formats() throws Exception {
        stubPage();
        Cookie session = logIn("ADMIN");

        for (String price : new String[] {"-1", "10.123", "123456789", "1e3"}) {
            String main = mainOf(mockMvc.perform(submit(post(PRICE), session, "monthlyPrice", price,
                    "individualSurchargePercent", "10", "reason", "Motivo")).andReturn().getResponse()
                    .getContentAsString());
            assertThat(main).as(price).contains("Ingresá un precio mensual de cero o más");
        }
        for (String surcharge : new String[] {"-5", "1000", "10.123", "abc"}) {
            String main = mainOf(mockMvc.perform(submit(post(PRICE), session, "monthlyPrice", "10",
                    "individualSurchargePercent", surcharge, "reason", "Motivo")).andReturn().getResponse()
                    .getContentAsString());
            assertThat(main).as(surcharge).contains("Ingresá un porcentaje válido");
        }
        WIRE_MOCK_SERVER.verify(0, putRequestedFor(urlPathEqualTo(PRICING_API)));
    }

    @Test
    @DisplayName("the API refusing the surcharge shows its Spanish message next to the field, with a 422, keeping "
            + "what was typed")
    void invalidSurchargeFromTheApi() throws Exception {
        stubPage();
        stubProblem("PUT", PRICING_API, 422, "INVALID_INDIVIDUAL_SURCHARGE");

        MvcResult result = mockMvc.perform(submit(post(PRICE), logIn("ADMIN"), validForm())).andReturn();
        String main = mainOf(result.getResponse().getContentAsString());

        assertThat(result.getResponse().getStatus()).isEqualTo(422);
        assertThat(main).containsPattern("<a href=\"#individualSurchargePercent\">El recargo por clase individual "
                        + "debe ser mayor a cero.</a>")
                .containsPattern("<input[^>]*id=\"monthlyPrice\"[^>]*value=\"30000,50\"")
                .containsPattern("<input[^>]*id=\"individualSurchargePercent\"[^>]*value=\"25\"")
                .contains("Ajuste").doesNotContain("secret-detail");
    }

    @Test
    @DisplayName("the API refusing the request as invalid is a general error above the form, with a 400")
    void invalidRequestFromTheApi() throws Exception {
        stubPage();
        stubProblem("PUT", PRICING_API, 400, "INVALID_REQUEST");

        MvcResult result = mockMvc.perform(submit(post(PRICE), logIn("ADMIN"), validForm())).andReturn();
        String main = mainOf(result.getResponse().getContentAsString());

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(main).containsPattern(ALERT_ERROR + "Revisá los datos e intentá de nuevo.</p>")
                .containsPattern("<input[^>]*id=\"monthlyPrice\"[^>]*value=\"30000,50\"")
                .doesNotContain("secret-detail");
    }

    @Test
    @DisplayName("an instructor publishing on a course that is not theirs gets the 403 notice")
    void publishNotOwned() throws Exception {
        stubPage();
        stubProblem("PUT", PRICING_API, 403, "PRICING_NOT_OWNED");

        MvcResult result = mockMvc.perform(submit(post(PRICE), logIn("INSTRUCTOR"), validForm())).andReturn();
        String main = mainOf(result.getResponse().getContentAsString());

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        assertThat(main).contains("Sin permiso").contains("No tenés permiso para gestionar el precio de este curso.")
                .doesNotContain("<form").doesNotContain("secret-detail");
    }

    @Test
    @DisplayName("publishing on a course the Billing API does not know gets the 404 notice")
    void publishCourseNotFound() throws Exception {
        stubPage();
        stubProblem("PUT", PRICING_API, 404, "PHYSICAL_COURSE_NOT_FOUND");

        MvcResult result = mockMvc.perform(submit(post(PRICE), logIn("ADMIN"), validForm())).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        assertThat(mainOf(result.getResponse().getContentAsString())).contains("No encontramos ese curso.");
    }

    @ParameterizedTest(name = "API status {0}")
    @ValueSource(ints = {401, 429, 500, 503})
    @DisplayName("a failing Billing API on publish is a 503 error above the form, keeping what was typed, with no "
            + "API detail in the page or the log")
    void publishUnavailable(int apiStatus, CapturedOutput output) throws Exception {
        stubPage();
        stubProblem("PUT", PRICING_API, apiStatus, "SOMETHING_ELSE");

        MvcResult result = mockMvc.perform(submit(post(PRICE), logIn("ADMIN"), validForm())).andReturn();
        String main = mainOf(result.getResponse().getContentAsString());

        assertThat(result.getResponse().getStatus()).isEqualTo(503);
        assertThat(main).containsPattern(ALERT_ERROR + "No pudimos guardar el precio. Intentá de nuevo en unos "
                        + "minutos.</p>")
                .containsPattern("<input[^>]*id=\"monthlyPrice\"[^>]*value=\"30000,50\"")
                .doesNotContain("secret-detail").doesNotContain("SOMETHING_ELSE");
        assertThat(output.getAll()).doesNotContain("secret-detail").doesNotContain(TestAccessTokens.withRole("ADMIN"));
    }

    @Test
    @DisplayName("publishing when the page cannot be drawn again gives the notice instead of a form")
    void publishRefusedAndPageUnavailable() throws Exception {
        stubCourse();
        stubProblem("GET", PRICING_API, 503, "SOMETHING_ELSE");

        MvcResult result = mockMvc.perform(submit(post(PRICE), logIn("ADMIN"), "monthlyPrice", "mil",
                "individualSurchargePercent", "10", "reason", "Motivo")).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(503);
        assertThat(mainOf(result.getResponse().getContentAsString())).contains("No pudimos cargar el precio")
                .doesNotContain("<form");
    }

    @Test
    @DisplayName("publishing on an id that is not a UUID is a 404 notice, without asking any API")
    void publishInvalidId() throws Exception {
        MvcResult result = mockMvc.perform(submit(post(BASE + "/xyz/precio"), logIn("ADMIN"), validForm()))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        WIRE_MOCK_SERVER.verify(0, anyRequestedFor(urlPathEqualTo(PRICING_API)));
    }

    // ---- links ----

    @Test
    @DisplayName("the course list links to the pricing of each course")
    void courseListLinksToPricing() throws Exception {
        stubCourse();

        String main = mainOfGet(BASE, logIn("INSTRUCTOR"));

        assertThat(main).contains("<a href=\"/gestion/cursos-presenciales/" + COURSE_ID + "/precio\">Precio"
                + "<span class=\"sr-only\"> del curso Salsa</span></a>");
    }

    @Test
    @DisplayName("the edit form links to the pricing of the course")
    void editFormLinksToPricing() throws Exception {
        stubCourse();

        String main = mainOfGet(BASE + "/" + COURSE_ID + "/editar", logIn("ADMIN"));

        assertThat(main).containsPattern("<a[^>]*href=\"/gestion/cursos-presenciales/" + COURSE_ID + "/precio\"");
    }
}
