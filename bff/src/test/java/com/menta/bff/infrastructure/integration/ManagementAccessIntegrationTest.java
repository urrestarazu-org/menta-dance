package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.client.WireMock;
import jakarta.servlet.http.Cookie;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Who may open what under {@code /gestion/**} (#354). The BFF only avoids showing useless screens: the
 * API decides the real authorization. Each case logs in for real against the stubbed Auth API and
 * reuses the session cookie.
 *
 * <p>There are no business screens behind most prefixes yet, so "allowed" is observed as 404 (the security
 * chain let the request through and nothing handles it) and "forbidden" as 403. The users screen exists, so
 * only its refusals are listed here; the administrator's access is covered by
 * {@code ManagementUsersIntegrationTest}.
 * </p>
 */
@DisplayName("Management area access Integration Tests")
class ManagementAccessIntegrationTest extends BaseIntegrationTest {

    private static final String ADMIN = "ADMIN";
    private static final String INSTRUCTOR = "INSTRUCTOR";
    private static final String RECEPTIONIST = "RECEPTIONIST";
    private static final String STUDENT = "STUDENT";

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

    @ParameterizedTest(name = "{0} opens the management home")
    @ValueSource(strings = {ADMIN, INSTRUCTOR, RECEPTIONIST})
    @DisplayName("every staff role opens GET /gestion")
    void staffOpenTheHome(String role) throws Exception {
        Cookie session = logIn(role);

        mockMvc.perform(get("/gestion").cookie(session)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("a student is refused the management home")
    void studentRefusedTheHome() throws Exception {
        Cookie session = logIn(STUDENT);

        mockMvc.perform(get("/gestion").cookie(session)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("an anonymous visitor is sent to the login page")
    void anonymousGoesToLogin() throws Exception {
        mockMvc.perform(get("/gestion"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/gestion/billing"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/gestion/cursos-presenciales"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(post("/gestion/cursos-presenciales/nuevo").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/gestion/cursos-virtuales"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/gestion/videos"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    static Stream<Arguments> prefixMatrix() {
        return Stream.of(
                // content and sessions: administrator and instructor
                Arguments.of("/gestion/contenido", ADMIN, true),
                Arguments.of("/gestion/contenido", INSTRUCTOR, true),
                Arguments.of("/gestion/contenido", RECEPTIONIST, false),
                Arguments.of("/gestion/contenido", STUDENT, false),
                Arguments.of("/gestion/contenido/cursos/1", INSTRUCTOR, true),
                Arguments.of("/gestion/contenido/cursos/1", RECEPTIONIST, false),
                Arguments.of("/gestion/sesiones", ADMIN, true),
                Arguments.of("/gestion/sesiones", INSTRUCTOR, true),
                Arguments.of("/gestion/sesiones", RECEPTIONIST, false),
                Arguments.of("/gestion/sesiones", STUDENT, false),
                // in-person courses and their sessions (#368): administrator and instructor, at any depth. Their
                // own access to the course screens that exist is not a 404 (they are served), so it is covered
                // by the course and session integration tests; the path below is one that no screen handles.
                Arguments.of("/gestion/cursos-presenciales", RECEPTIONIST, false),
                Arguments.of("/gestion/cursos-presenciales", STUDENT, false),
                Arguments.of("/gestion/cursos-presenciales/nuevo", RECEPTIONIST, false),
                Arguments.of("/gestion/cursos-presenciales/1/sin-pantalla", ADMIN, true),
                Arguments.of("/gestion/cursos-presenciales/1/sin-pantalla", INSTRUCTOR, true),
                Arguments.of("/gestion/cursos-presenciales/1/sin-pantalla", RECEPTIONIST, false),
                Arguments.of("/gestion/cursos-presenciales/1/sin-pantalla", STUDENT, false),
                // virtual courses (#367): administrator and instructor, at any depth. The list itself is served
                // (not a 404), so its allowed case is covered by ManagementVirtualCoursesIntegrationTest.
                Arguments.of("/gestion/cursos-virtuales", RECEPTIONIST, false),
                Arguments.of("/gestion/cursos-virtuales", STUDENT, false),
                Arguments.of("/gestion/cursos-virtuales/1/sin-pantalla", ADMIN, true),
                Arguments.of("/gestion/cursos-virtuales/1/sin-pantalla", INSTRUCTOR, true),
                Arguments.of("/gestion/cursos-virtuales/1/sin-pantalla", RECEPTIONIST, false),
                Arguments.of("/gestion/cursos-virtuales/1/sin-pantalla", STUDENT, false),
                // videos (#842): administrator and instructor, at any depth; only deleting is administrator only.
                // The list, rename and delete screens are served (not a 404), so their allowed cases are covered by
                // the video integration tests.
                Arguments.of("/gestion/videos", RECEPTIONIST, false),
                Arguments.of("/gestion/videos", STUDENT, false),
                Arguments.of("/gestion/videos/1/sin-pantalla", ADMIN, true),
                Arguments.of("/gestion/videos/1/sin-pantalla", INSTRUCTOR, true),
                Arguments.of("/gestion/videos/1/sin-pantalla", RECEPTIONIST, false),
                Arguments.of("/gestion/videos/1/sin-pantalla", STUDENT, false),
                Arguments.of("/gestion/videos/1/borrar", INSTRUCTOR, false),
                Arguments.of("/gestion/videos/1/borrar", RECEPTIONIST, false),
                Arguments.of("/gestion/videos/1/borrar", STUDENT, false),
                Arguments.of("/gestion/videos/1/otra/borrar", INSTRUCTOR, true),
                // reception: receptionist and administrator. Their own access to the screens that exist is not
                // a 404 (they are served), so it is covered by ManagementReceptionIntegrationTest.
                Arguments.of("/gestion/recepcion", INSTRUCTOR, false),
                Arguments.of("/gestion/recepcion", STUDENT, false),
                Arguments.of("/gestion/recepcion/asistencia", RECEPTIONIST, true),
                Arguments.of("/gestion/recepcion/asistencia", INSTRUCTOR, false),
                // billing and devices: administrator only
                Arguments.of("/gestion/billing", ADMIN, true),
                Arguments.of("/gestion/billing", INSTRUCTOR, false),
                Arguments.of("/gestion/billing", RECEPTIONIST, false),
                Arguments.of("/gestion/billing", STUDENT, false),
                Arguments.of("/gestion/billing/pagos/1", RECEPTIONIST, false),
                // devices (#372): the list and its screens are served (not a 404), so the administrator's own
                // access is covered by ManagementDevicesIntegrationTest; the path below is one no screen handles.
                Arguments.of("/gestion/dispositivos", INSTRUCTOR, false),
                Arguments.of("/gestion/dispositivos", RECEPTIONIST, false),
                Arguments.of("/gestion/dispositivos", STUDENT, false),
                Arguments.of("/gestion/dispositivos/nuevo", INSTRUCTOR, false),
                Arguments.of("/gestion/dispositivos/1/revocar", RECEPTIONIST, false),
                Arguments.of("/gestion/dispositivos/1/sin-pantalla", ADMIN, true),
                Arguments.of("/gestion/dispositivos/1/sin-pantalla", INSTRUCTOR, false),
                // users: administrator only. The administrator's own access is not a 404 (the screen
                // exists), so it is covered by ManagementUsersIntegrationTest.
                Arguments.of("/gestion/usuarios", INSTRUCTOR, false),
                Arguments.of("/gestion/usuarios", RECEPTIONIST, false),
                Arguments.of("/gestion/usuarios", STUDENT, false),
                Arguments.of("/gestion/usuarios/nuevo", INSTRUCTOR, false),
                // manual payment proof (#370): administrator only. Its allowed case is not a 404 (the endpoint
                // exists), so it is covered by ManagementPaymentProofIntegrationTest.
                Arguments.of("/gestion/pagos/1/comprobante", INSTRUCTOR, false),
                Arguments.of("/gestion/pagos/1/comprobante", RECEPTIONIST, false),
                Arguments.of("/gestion/pagos/1/comprobante", STUDENT, false),
                Arguments.of("/gestion/pagos/otra-cosa", ADMIN, true),
                // any prefix nobody planned stays closed to everyone but the administrator
                Arguments.of("/gestion/otra-cosa", ADMIN, true),
                Arguments.of("/gestion/otra-cosa", INSTRUCTOR, false),
                Arguments.of("/gestion/otra-cosa", RECEPTIONIST, false),
                Arguments.of("/gestion/otra-cosa", STUDENT, false),
                Arguments.of("/gestion/otra/cosa/mas", RECEPTIONIST, false));
    }

    @ParameterizedTest(name = "{0} as {1}: allowed={2}")
    @MethodSource("prefixMatrix")
    @DisplayName("each /gestion prefix admits only its roles (allowed = 404, nothing handles it; refused = 403)")
    void prefixMatrixIsEnforced(String path, String role, boolean allowed) throws Exception {
        Cookie session = logIn(role);

        mockMvc.perform(get(path).cookie(session))
                .andExpect(allowed ? status().isNotFound() : status().isForbidden());
    }

    @ParameterizedTest(name = "{0} is refused for POST /gestion/billing/anything")
    @ValueSource(strings = {INSTRUCTOR, RECEPTIONIST, STUDENT})
    @DisplayName("the prefix rules apply to every verb, not only GET")
    void prefixRulesCoverEveryVerb(String role) throws Exception {
        Cookie session = logIn(role);

        mockMvc.perform(post("/gestion/billing/anything").cookie(session).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{1} as POST {0}: allowed={2}")
    @CsvSource({
        "/gestion/cursos-presenciales/1/sin-pantalla, ADMIN, true",
        "/gestion/cursos-presenciales/1/sin-pantalla, INSTRUCTOR, true",
        "/gestion/cursos-presenciales/1/sin-pantalla, RECEPTIONIST, false",
        "/gestion/cursos-presenciales/1/sin-pantalla, STUDENT, false",
        "/gestion/cursos-virtuales/1/sin-pantalla, ADMIN, true",
        "/gestion/cursos-virtuales/1/sin-pantalla, INSTRUCTOR, true",
        "/gestion/cursos-virtuales/1/sin-pantalla, RECEPTIONIST, false",
        "/gestion/cursos-virtuales/1/sin-pantalla, STUDENT, false",
        "/gestion/videos/1/sin-pantalla, ADMIN, true",
        "/gestion/videos/1/sin-pantalla, INSTRUCTOR, true",
        "/gestion/videos/1/sin-pantalla, RECEPTIONIST, false",
        "/gestion/videos/1/sin-pantalla, STUDENT, false",
        "/gestion/videos/1/borrar, INSTRUCTOR, false"
    })
    @DisplayName("the courses rules apply to every verb: staff who manage them pass, the rest get a 403")
    void courseManagementRuleCoversEveryVerb(String path, String role, boolean allowed) throws Exception {
        Cookie session = logIn(role);

        mockMvc.perform(post(path).cookie(session).with(csrf()))
                .andExpect(allowed ? status().isNotFound() : status().isForbidden());
    }
}
