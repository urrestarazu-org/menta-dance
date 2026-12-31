package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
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
import com.github.tomakehurst.wiremock.http.Fault;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.redis.connection.DataType;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The administrator's QR readers screens under {@code /gestion/dispositivos} (#372, US-PHYSICAL-007): who may use them,
 * what the list renders, what each action sends to the Physical API, how a secret is shown exactly once (straight from
 * the POST, never cached nor kept in the session or a log), and how each failure reads. Each case logs in for real
 * against the stubbed Auth API and reuses the session cookie.
 */
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Management devices Integration Tests")
class ManagementDevicesIntegrationTest extends BaseIntegrationTest {

    private static final String LIST = "/gestion/dispositivos";
    private static final String DEVICES_API = "/api/v1/admin/physical/devices";
    private static final String DEVICE_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String REVOKED_ID = "0a1b2c3d-1d2a-4e3b-9c4d-5b6f7c8e9f00";
    private static final String ROTATE_URL = LIST + "/" + DEVICE_ID + "/rotar-secreto";
    private static final String REVOKE_URL = LIST + "/" + DEVICE_ID + "/revocar";
    private static final String SECRET = "raw-device-secret-9f8e7d6c5b4a";
    private static final String UNAVAILABLE_LIST =
            "No pudimos cargar los dispositivos en este momento. Intentá nuevamente en unos minutos.";

    private static String device(String id, String name, String status, String expiresAt) {
        return ("{\"id\":\"%s\",\"name\":\"%s\",\"location\":\"Planta baja\",\"status\":\"%s\",\"expiresAt\":%s,"
                + "\"createdAt\":\"2026-12-01T10:00:00Z\",\"updatedAt\":\"2026-12-01T10:00:00Z\"}")
                .formatted(id, name, status, expiresAt == null ? "null" : "\"" + expiresAt + "\"");
    }

    private static String activeDevice() {
        return device(DEVICE_ID, "Recepción - entrada", "ACTIVE", "2028-01-01T02:59:59Z");
    }

    private static void stub(String method, String path, int status, String contentType, String body) {
        WIRE_MOCK_SERVER.stubFor(WireMock.request(method, urlPathMatching(path)).willReturn(aResponse()
                .withStatus(status).withHeader("Content-Type", contentType).withBody(body)));
    }

    private static void stubList(String... devices) {
        stub("GET", DEVICES_API, 200, "application/json",
                "{\"devices\":[%s]}".formatted(String.join(",", devices)));
    }

    private static void stubProblem(String method, String path, int status, String code) {
        stub(method, path, status, "application/problem+json",
                ("{\"type\":\"https://menta.dance/problems/x\",\"status\":%d,\"detail\":\"secret-detail\","
                        + "\"code\":\"%s\"}").formatted(status, code));
    }

    private static String secretAnswer(String deviceJson) {
        return "{\"device\":%s,\"secret\":\"%s\"}".formatted(deviceJson, SECRET);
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

    private static MockHttpServletRequestBuilder register(Cookie session, String name, String location,
            String expiresOn) {
        MockHttpServletRequestBuilder request = post(LIST).cookie(session).with(csrf())
                .param("name", name).param("location", location);
        return expiresOn == null ? request : request.param("expiresOn", expiresOn);
    }

    private String mainPage(Cookie session, String path) throws Exception {
        return mainOf(mockMvc.perform(get(path).cookie(session)).andReturn().getResponse().getContentAsString());
    }

    private static void verifyNoDeviceWrite() {
        WIRE_MOCK_SERVER.verify(0, postRequestedFor(urlPathMatching(DEVICES_API + ".*")));
    }

    private static String alertWith(String message) {
        return "<[^>]*role=\"alert\"[^>]*>\\s*<p>" + message + "</p>";
    }

    /** Whether any value or field stored in Redis (where the HTTP sessions live) contains {@code needle}. */
    private boolean redisHolds(String needle) {
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            Set<byte[]> keys = connection.keyCommands().keys("*".getBytes(StandardCharsets.UTF_8));
            assertThat(keys).as("the session must be stored in Redis for this check to mean anything").isNotEmpty();
            for (byte[] key : keys) {
                DataType type = connection.keyCommands().type(key);
                if (type == DataType.HASH) {
                    for (Map.Entry<byte[], byte[]> entry : connection.hashCommands().hGetAll(key).entrySet()) {
                        if (contains(entry.getKey(), needle) || contains(entry.getValue(), needle)) {
                            return true;
                        }
                    }
                } else if (type == DataType.STRING && contains(connection.stringCommands().get(key), needle)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static boolean contains(byte[] bytes, String needle) {
        return bytes != null && new String(bytes, StandardCharsets.ISO_8859_1).contains(needle);
    }

    private static boolean sessionHolds(MvcResult result, String needle) {
        HttpSession session = result.getRequest().getSession(false);
        if (session == null) {
            return false;
        }
        return Collections.list(session.getAttributeNames()).stream()
                .anyMatch(name -> String.valueOf(session.getAttribute(name)).contains(needle));
    }

    /** The secret page: never cached, never a redirect, nothing flashed, and the secret in a labelled read-only box. */
    private static String assertSecretPage(MvcResult result) throws Exception {
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        assertThat(result.getResponse().getHeader("Pragma")).isEqualTo("no-cache");
        assertThat(result.getResponse().getRedirectedUrl()).isNull();
        assertThat(result.getFlashMap().isEmpty()).isTrue();
        assertThat(result.getModelAndView()).isNotNull();
        String main = mainOf(result.getResponse().getContentAsString());
        assertThat(main)
                .containsPattern("<label[^>]*for=\"device-secret\"[^>]*>Secreto del lector</label>")
                .containsPattern("<input[^>]*id=\"device-secret\"[^>]*readonly[^>]*value=\"" + SECRET + "\"")
                .contains("Copiá el secreto ahora: no se vuelve a mostrar.")
                .contains("si lo perdés, rotá el secreto desde el listado")
                .containsPattern("<a[^>]*href=\"/gestion/dispositivos\"[^>]*>Volver a los dispositivos</a>");
        return main;
    }

    // ---- access ----

    @ParameterizedTest(name = "{0} is refused")
    @ValueSource(strings = {"INSTRUCTOR", "RECEPTIONIST", "STUDENT"})
    @DisplayName("every other role gets a 403 on every screen and action, and the API is never asked")
    void otherRolesAreRefused(String role) throws Exception {
        Cookie session = logIn(role);

        mockMvc.perform(get(LIST).cookie(session)).andExpect(status().isForbidden());
        mockMvc.perform(get(LIST + "/nuevo").cookie(session)).andExpect(status().isForbidden());
        mockMvc.perform(get(ROTATE_URL).cookie(session)).andExpect(status().isForbidden());
        mockMvc.perform(get(REVOKE_URL).cookie(session)).andExpect(status().isForbidden());
        mockMvc.perform(register(session, "Lector", "Sala 1", null)).andExpect(status().isForbidden());
        mockMvc.perform(post(ROTATE_URL).cookie(session).with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post(REVOKE_URL).cookie(session).with(csrf())).andExpect(status().isForbidden());

        WIRE_MOCK_SERVER.verify(0, anyRequestedFor(urlPathMatching(DEVICES_API + ".*")));
    }

    @Test
    @DisplayName("an anonymous visitor is sent to the login page, and the API is not asked")
    void anonymousGoesToLogin() throws Exception {
        mockMvc.perform(get(LIST)).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(post(ROTATE_URL).with(csrf())).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        WIRE_MOCK_SERVER.verify(0, anyRequestedFor(urlPathMatching(DEVICES_API + ".*")));
    }

    @Test
    @DisplayName("a submission without a CSRF token is refused even for an administrator")
    void submissionsNeedCsrf() throws Exception {
        stub("POST", DEVICES_API + ".*", 200, "application/json", secretAnswer(activeDevice()));
        Cookie session = logIn("ADMIN");

        mockMvc.perform(post(LIST).cookie(session).param("name", "Lector").param("location", "Sala 1"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(ROTATE_URL).cookie(session)).andExpect(status().isForbidden());
        mockMvc.perform(post(REVOKE_URL).cookie(session)).andExpect(status().isForbidden());

        verifyNoDeviceWrite();
    }

    // ---- list ----

    @Test
    @DisplayName("list: an accessible table with each state, the expiry in the academy's zone and actions only for "
            + "readers that are not revoked")
    void listRendersTheDevices() throws Exception {
        stubList(activeDevice(), device(REVOKED_ID, "Salón B", "REVOKED", null),
                device("1b2c3d4e-1d2a-4e3b-9c4d-5b6f7c8e9f00", "Viejo", "ACTIVE", "2020-01-01T00:00:00Z"));
        Cookie session = logIn("ADMIN");

        MvcResult result = mockMvc.perform(get(LIST).cookie(session)).andExpect(status().isOk()).andReturn();

        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        String main = mainOf(result.getResponse().getContentAsString());
        assertThat(main)
                .containsPattern("<a[^>]*aria-current=\"page\"[^>]*>\\s*Dispositivos\\s*</a>")
                .contains("Lectores QR (<span>3</span> en total)")
                .contains("<th scope=\"col\" class=\"p-3 font-semibold\">Nombre</th>")
                .contains("<th scope=\"col\" class=\"p-3 font-semibold\">Ubicación</th>")
                .contains("<th scope=\"col\" class=\"p-3 font-semibold\">Vencimiento</th>")
                .doesNotContain("Último uso")
                .containsPattern("<span class=\"badge badge-success\">Activo</span>")
                .containsPattern("<span class=\"badge badge-danger\">Revocado</span>")
                .containsPattern("<span class=\"badge badge-warning\">Vencido</span>")
                .containsPattern("<time datetime=\"2028-01-01T02:59:59Z\">31 de diciembre de 2027, 23:59</time>")
                .contains("Sin vencimiento")
                .contains("href=\"/gestion/dispositivos/" + DEVICE_ID + "/rotar-secreto\"")
                .contains("href=\"/gestion/dispositivos/" + DEVICE_ID + "/revocar\"")
                .doesNotContain("/gestion/dispositivos/" + REVOKED_ID)
                .contains("Sin acciones")
                .containsPattern("<a[^>]*href=\"/gestion/dispositivos/nuevo\"[^>]*>Registrar lector</a>");
        WIRE_MOCK_SERVER.verify(1, WireMock.getRequestedFor(urlEqualTo(DEVICES_API))
                .withHeader("Authorization", equalTo("Bearer " + TestAccessTokens.withRole("ADMIN"))));
    }

    @Test
    @DisplayName("list: no reader is an informative notice, not a table")
    void emptyList() throws Exception {
        stubList();

        String main = mainPage(logIn("ADMIN"), LIST);

        assertThat(main).contains("Todavía no hay lectores registrados.").doesNotContain("<table");
    }

    @Test
    @DisplayName("list: an API failure is a 503 with an alert and no API detail")
    void unavailableList(CapturedOutput output) throws Exception {
        stubProblem("GET", DEVICES_API, 500, "SOMETHING");

        MvcResult result = mockMvc.perform(get(LIST).cookie(logIn("ADMIN")))
                .andExpect(status().isServiceUnavailable()).andReturn();

        assertThat(mainOf(result.getResponse().getContentAsString()))
                .containsPattern(alertWith(UNAVAILABLE_LIST)).doesNotContain("secret-detail");
        assertThat(output.getAll()).doesNotContain(TestAccessTokens.withRole("ADMIN"));
    }

    @Test
    @DisplayName("the Dispositivos section is in the administrator's navigation")
    void navigationOffersTheSection() throws Exception {
        assertThat(mainPage(logIn("ADMIN"), "/gestion"))
                .containsPattern("<a[^>]*href=\"/gestion/dispositivos\"[^>]*>\\s*Dispositivos\\s*</a>");
    }

    // ---- register ----

    @Test
    @DisplayName("register: the form has labelled fields and is not cached")
    void registrationForm() throws Exception {
        MvcResult result = mockMvc.perform(get(LIST + "/nuevo").cookie(logIn("ADMIN")))
                .andExpect(status().isOk()).andReturn();

        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        assertThat(mainOf(result.getResponse().getContentAsString()))
                .containsPattern("<label[^>]*for=\"name\"[^>]*>Nombre</label>")
                .containsPattern("<label[^>]*for=\"location\"[^>]*>Ubicación</label>")
                .containsPattern("<label[^>]*for=\"expiresOn\"[^>]*>Vencimiento \\(opcional\\)</label>")
                .containsPattern("<input[^>]*type=\"date\"[^>]*name=\"expiresOn\"")
                .contains("name=\"_csrf\"");
    }

    @Test
    @DisplayName("register: shows the secret once from the POST itself; it is never cached, redirected, flashed, "
            + "kept in the session or logged")
    void registrationShowsTheSecretOnce(CapturedOutput output) throws Exception {
        stub("POST", DEVICES_API, 201, "application/json", secretAnswer(activeDevice()));
        Cookie session = logIn("ADMIN");

        MvcResult result = mockMvc.perform(register(session, " Recepción - entrada ", "Planta baja", "2027-12-31"))
                .andReturn();

        String main = assertSecretPage(result);
        assertThat(main).contains("<h1 class=\"mb-6\">Lector registrado</h1>")
                .contains("Recepción - entrada").doesNotContain("El secreto anterior ya no funciona");
        WIRE_MOCK_SERVER.verify(1, postRequestedFor(urlEqualTo(DEVICES_API))
                .withHeader("Authorization", equalTo("Bearer " + TestAccessTokens.withRole("ADMIN")))
                .withRequestBody(equalToJson("{\"name\":\"Recepción - entrada\",\"location\":\"Planta baja\","
                        + "\"expiresAt\":\"2028-01-01T02:59:59Z\"}")));
        // The secret lives only in that response: not in the session, the next page or a log.
        assertThat(sessionHolds(result, SECRET)).isFalse();
        assertThat(redisHolds("SPRING_SECURITY_CONTEXT")).as("control: the scan does read the session").isTrue();
        assertThat(redisHolds(SECRET)).isFalse();
        stubList(activeDevice());
        assertThat(mainPage(session, LIST)).doesNotContain(SECRET);
        assertThat(mainPage(session, LIST + "/nuevo")).doesNotContain(SECRET);
        assertThat(output.getAll()).doesNotContain(SECRET).doesNotContain(TestAccessTokens.withRole("ADMIN"));
    }

    @Test
    @DisplayName("register: without an expiry the API gets none")
    void registrationWithoutExpiry() throws Exception {
        stub("POST", DEVICES_API, 201, "application/json", secretAnswer(activeDevice()));

        mockMvc.perform(register(logIn("ADMIN"), "Lector", "Sala 1", "")).andExpect(status().isOk());

        WIRE_MOCK_SERVER.verify(1, postRequestedFor(urlEqualTo(DEVICES_API)).withRequestBody(
                equalToJson("{\"name\":\"Lector\",\"location\":\"Sala 1\",\"expiresAt\":null}")));
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvSource(delimiter = '|', value = {
        "''            | Sala 1 | ''         | Ingresá el nombre del lector",
        "Lector        | '  '   | ''         | Ingresá la ubicación del lector",
        "LONG_NAME     | Sala 1 | ''         | El nombre no puede superar los 120 caracteres",
        "Lector        | LONG   | ''         | La ubicación no puede superar los 160 caracteres",
        "Lector        | Sala 1 | 31/12/2027 | Ingresá una fecha válida con el formato AAAA-MM-DD",
        "Lector        | Sala 1 | 2027-02-30 | Ingresá una fecha válida con el formato AAAA-MM-DD",
        "Lector        | Sala 1 | 2020-01-01 | Elegí un día de hoy en adelante"})
    @DisplayName("register: invalid data comes back to the form as a field error, and the API is not asked")
    void registrationValidation(String name, String location, String expiresOn, String message) throws Exception {
        String actualName = "LONG_NAME".equals(name) ? "x".repeat(121) : name;
        String actualLocation = "LONG".equals(location) ? "y".repeat(161) : location;

        MvcResult result = mockMvc.perform(register(logIn("ADMIN"), actualName, actualLocation, expiresOn))
                .andExpect(status().isBadRequest()).andReturn();

        assertThat(mainOf(result.getResponse().getContentAsString()))
                .contains("<p class=\"field-error\">" + message + "</p>")
                .contains("Hay 1 error en el formulario");
        verifyNoDeviceWrite();
    }

    @ParameterizedTest(name = "API {0}")
    @CsvSource({
        "400, Revisá los datos e intentá de nuevo.",
        "403, No pudimos registrar el lector. Probá de nuevo en unos minutos.",
        "500, No pudimos registrar el lector. Probá de nuevo en unos minutos."})
    @DisplayName("register: a refusal or failure of the API is a general error on the form, with no API detail")
    void registrationApiFailures(int status, String message, CapturedOutput output) throws Exception {
        stubProblem("POST", DEVICES_API, status, "SOMETHING");

        MvcResult result = mockMvc.perform(register(logIn("ADMIN"), "Lector", "Sala 1", null)).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(status == 400 ? 400 : 503);
        assertThat(mainOf(result.getResponse().getContentAsString()))
                .containsPattern(alertWith(message)).doesNotContain("secret-detail")
                .containsPattern("<input[^>]*id=\"name\"[^>]*value=\"Lector\"");
        assertThat(output.getAll()).doesNotContain("secret-detail");
    }

    @Test
    @DisplayName("register: an API that does not answer is a general error on the form")
    void registrationTransportFault() throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.post(urlEqualTo(DEVICES_API))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        MvcResult result = mockMvc.perform(register(logIn("ADMIN"), "Lector", "Sala 1", null))
                .andExpect(status().isServiceUnavailable()).andReturn();

        assertThat(mainOf(result.getResponse().getContentAsString())).containsPattern(
                alertWith("No pudimos registrar el lector. Probá de nuevo en unos minutos."));
    }

    // ---- rotate ----

    @Test
    @DisplayName("rotate: the confirmation names the reader and posts with a CSRF token")
    void rotateConfirmation() throws Exception {
        stub("GET", DEVICES_API + "/" + DEVICE_ID, 200, "application/json", activeDevice());

        MvcResult result = mockMvc.perform(get(ROTATE_URL).cookie(logIn("ADMIN")))
                .andExpect(status().isOk()).andReturn();

        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        assertThat(mainOf(result.getResponse().getContentAsString()))
                .contains("¿Rotar el secreto del lector «<strong>Recepción - entrada</strong>»")
                .containsPattern("<form[^>]*action=\"" + ROTATE_URL + "\"[^>]*method=\"post\"")
                .contains("name=\"_csrf\"")
                .contains("Sí, rotar el secreto");
    }

    @Test
    @DisplayName("rotate: shows the new secret once from the POST itself, never cached, flashed, in the session "
            + "or logs")
    void rotateShowsTheSecretOnce(CapturedOutput output) throws Exception {
        stub("POST", DEVICES_API + "/" + DEVICE_ID + "/rotate-secret", 200, "application/json",
                secretAnswer(activeDevice()));
        Cookie session = logIn("ADMIN");

        MvcResult result = mockMvc.perform(post(ROTATE_URL).cookie(session).with(csrf())).andReturn();

        assertThat(assertSecretPage(result)).contains("<h1 class=\"mb-6\">Nuevo secreto del lector</h1>")
                .contains("El secreto anterior ya no funciona: actualizá el lector con este.");
        WIRE_MOCK_SERVER.verify(1, postRequestedFor(urlEqualTo(DEVICES_API + "/" + DEVICE_ID + "/rotate-secret"))
                .withHeader("Authorization", equalTo("Bearer " + TestAccessTokens.withRole("ADMIN"))));
        assertThat(sessionHolds(result, SECRET)).isFalse();
        assertThat(redisHolds(SECRET)).isFalse();
        stubList(activeDevice());
        assertThat(mainPage(session, LIST)).doesNotContain(SECRET);
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
        "409, DEVICE_REVOKED, El lector está revocado: no se puede rotar su secreto.",
        "404, DEVICE_NOT_FOUND, No encontramos ese lector.",
        "400, INVALID_REQUEST, Revisá los datos e intentá de nuevo.",
        "500, SOMETHING, No pudimos rotar el secreto. Probá de nuevo en unos minutos."})
    @DisplayName("rotate: each failure is an alert on the list, once, with no API detail")
    void rotateFailures(int status, String code, String message) throws Exception {
        stubProblem("POST", DEVICES_API + "/.*/rotate-secret", status, code);
        stubList(activeDevice());
        Cookie session = logIn("ADMIN");

        mockMvc.perform(post(ROTATE_URL).cookie(session).with(csrf())).andExpect(redirectedUrl(LIST));

        assertThat(mainPage(session, LIST)).containsPattern(alertWith(message)).doesNotContain("secret-detail");
        assertThat(mainPage(session, LIST)).doesNotContain(message);
    }

    @Test
    @DisplayName("rotate: a revoked reader's confirmation says so and offers no form")
    void rotateConfirmationOfARevokedReader() throws Exception {
        stub("GET", DEVICES_API + "/" + REVOKED_ID, 200, "application/json",
                device(REVOKED_ID, "Salón B", "REVOKED", null));

        String main = mainPage(logIn("ADMIN"), LIST + "/" + REVOKED_ID + "/rotar-secreto");

        assertThat(main).contains("Este lector está revocado: no se puede rotar su secreto.")
                .doesNotContain("<form").doesNotContain("Sí, rotar el secreto");
    }

    // ---- revoke ----

    @Test
    @DisplayName("revoke: the confirmation names the reader and warns it cannot be undone")
    void revokeConfirmation() throws Exception {
        stub("GET", DEVICES_API + "/" + DEVICE_ID, 200, "application/json", activeDevice());

        String main = mainPage(logIn("ADMIN"), REVOKE_URL);

        assertThat(main).contains("¿Revocar el lector «<strong>Recepción - entrada</strong>»")
                .contains("Esta acción no se puede deshacer.")
                .containsPattern("<form[^>]*action=\"" + REVOKE_URL + "\"[^>]*method=\"post\"")
                .contains("name=\"_csrf\"");
    }

    @Test
    @DisplayName("revoke: confirming revokes the reader and the list says so once")
    void revokeConfirmed() throws Exception {
        stub("POST", DEVICES_API + "/" + DEVICE_ID + "/revoke", 200, "application/json",
                device(DEVICE_ID, "Recepción - entrada", "REVOKED", null));
        stubList(device(DEVICE_ID, "Recepción - entrada", "REVOKED", null));
        Cookie session = logIn("ADMIN");

        MvcResult result = mockMvc.perform(post(REVOKE_URL).cookie(session).with(csrf()))
                .andExpect(redirectedUrl(LIST)).andReturn();

        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        WIRE_MOCK_SERVER.verify(1, postRequestedFor(urlEqualTo(DEVICES_API + "/" + DEVICE_ID + "/revoke"))
                .withHeader("Authorization", equalTo("Bearer " + TestAccessTokens.withRole("ADMIN"))));
        String message = "Revocamos el lector «Recepción - entrada». Ya no se acepta para registrar asistencia.";
        String first = mainPage(session, LIST);
        assertThat(first).containsPattern("<[^>]*role=\"status\"[^>]*>\\s*<p>" + message + "</p>")
                .containsPattern("<span class=\"badge badge-danger\">Revocado</span>")
                .doesNotContain("/revocar\"");
        assertThat(mainPage(session, LIST)).doesNotContain(message);
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
        "409, DEVICE_ALREADY_REVOKED, El lector ya estaba revocado.",
        "404, DEVICE_NOT_FOUND, No encontramos ese lector.",
        "409, SOMETHING_ELSE, No pudimos revocar el lector. Probá de nuevo en unos minutos.",
        "503, SOMETHING, No pudimos revocar el lector. Probá de nuevo en unos minutos."})
    @DisplayName("revoke: each failure is an alert on the list, with no API detail")
    void revokeFailures(int status, String code, String message, CapturedOutput output) throws Exception {
        stubProblem("POST", DEVICES_API + "/.*/revoke", status, code);
        stubList(activeDevice());
        Cookie session = logIn("ADMIN");

        mockMvc.perform(post(REVOKE_URL).cookie(session).with(csrf())).andExpect(redirectedUrl(LIST));

        assertThat(mainPage(session, LIST)).containsPattern(alertWith(message)).doesNotContain("secret-detail");
        assertThat(output.getAll()).doesNotContain("secret-detail");
    }

    @Test
    @DisplayName("revoke: a revoked reader's confirmation says so and offers no form")
    void revokeConfirmationOfARevokedReader() throws Exception {
        stub("GET", DEVICES_API + "/" + REVOKED_ID, 200, "application/json",
                device(REVOKED_ID, "Salón B", "REVOKED", null));

        String main = mainPage(logIn("ADMIN"), LIST + "/" + REVOKED_ID + "/revocar");

        assertThat(main).contains("Este lector ya está revocado.").doesNotContain("<form");
    }

    // ---- ids and lookups ----

    @ParameterizedTest(name = "id {0}")
    @ValueSource(strings = {"not-a-uuid", "1", "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5g"})
    @DisplayName("an id that is not a UUID: the confirmations are a 404 and the actions an alert, without asking the "
            + "API")
    void malformedIdsNeverReachTheApi(String id) throws Exception {
        stubList(activeDevice());
        Cookie session = logIn("ADMIN");

        mockMvc.perform(get(LIST + "/" + id + "/rotar-secreto").cookie(session)).andExpect(status().isNotFound());
        mockMvc.perform(get(LIST + "/" + id + "/revocar").cookie(session)).andExpect(status().isNotFound());
        mockMvc.perform(post(LIST + "/" + id + "/rotar-secreto").cookie(session).with(csrf()))
                .andExpect(redirectedUrl(LIST));
        mockMvc.perform(post(LIST + "/" + id + "/revocar").cookie(session).with(csrf()))
                .andExpect(redirectedUrl(LIST));

        assertThat(mainPage(session, LIST)).containsPattern(alertWith("Revisá los datos e intentá de nuevo."));
        WIRE_MOCK_SERVER.verify(0, anyRequestedFor(urlPathMatching(DEVICES_API + "/.+")));
    }

    @Test
    @DisplayName("a confirmation of a reader that does not exist is a 404 page")
    void confirmationOfAMissingReader() throws Exception {
        stubProblem("GET", DEVICES_API + "/.*", 404, "DEVICE_NOT_FOUND");

        MvcResult result = mockMvc.perform(get(REVOKE_URL).cookie(logIn("ADMIN")))
                .andExpect(status().isNotFound()).andReturn();

        assertThat(mainOf(result.getResponse().getContentAsString())).contains("Lector no encontrado")
                .contains("Volver a los dispositivos").doesNotContain("secret-detail");
    }

    @Test
    @DisplayName("a confirmation while the API is down is a 503 page")
    void confirmationWhileTheApiIsDown() throws Exception {
        stubProblem("GET", DEVICES_API + "/.*", 500, "SOMETHING");

        MvcResult result = mockMvc.perform(get(ROTATE_URL).cookie(logIn("ADMIN")))
                .andExpect(status().isServiceUnavailable()).andReturn();

        assertThat(mainOf(result.getResponse().getContentAsString())).contains("No pudimos cargar el lector");
    }
}
