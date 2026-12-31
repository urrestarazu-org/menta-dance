package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static com.menta.bff.infrastructure.integration.HtmlSections.mainOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.client.MappingBuilder;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Lesson progress from the student's lesson page (#364, US-VIRTUAL-005): the «Marcar como completada» form, the
 * resume position rendered for the player and the JSON endpoint the player saves its position through. Full stack
 * against WireMock: real security chain (session, CSRF), real templates.
 */
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Lesson progress Integration Tests")
class LessonProgressIntegrationTest extends BaseIntegrationTest {

    private static final String COURSE_ID = "5d2c7a10-8b4e-4f3a-9c1d-0e6f7a8b9c0d";
    private static final String LESSON_ID = "0b6f1e9a-3c1d-4f6e-9a7b-2c8d4e5f6a7b";
    private static final String NEXT_LESSON_ID = "7e8f9a0b-1c2d-4e3f-8a9b-0c1d2e3f4a5b";
    private static final String LESSON_PAGE = "/courses/" + COURSE_ID + "/lessons/" + LESSON_ID;
    private static final String COMPLETE_ROUTE = LESSON_PAGE + "/completar";
    private static final String POSITION_ROUTE = LESSON_PAGE + "/progress";
    private static final String API_LESSON = "/api/v1/virtual/lessons/" + LESSON_ID;
    private static final String API_PROGRESS = API_LESSON + "/progress";
    private static final String API_COMPLETE = API_LESSON + "/complete";
    private static final String STREAM_URL = "https://cdn.mentadance.test/stream/lesson.m3u8";

    private String accessToken;

    private static final String COURSE_DETAIL_BODY =
            """
            {
              "courseId": "%1$s", "title": "Ballet Básico", "description": "Introducción",
              "thumbnailUrl": "https://cdn/thumb.jpg", "category": "ballet", "level": "beginner", "isPremium": true,
              "modules": [{"moduleId": "m-1", "title": "Módulo 1", "order": 1, "lessons": [
                {"lessonId": "%2$s", "title": "Postura básica", "duration": "05:00", "isFree": true, "order": 1},
                {"lessonId": "%3$s", "title": "Giro avanzado", "duration": "08:00", "isFree": false, "order": 2}
              ]}],
              "stats": {"moduleCount": 1, "lessonCount": 2, "totalDuration": "13m"}
            }
            """.formatted(COURSE_ID, LESSON_ID, NEXT_LESSON_ID);

    private static final String LESSON_BODY =
            """
            {
              "lesson": {"lessonId": "%s", "title": "Postura básica", "description": "Introducción a la postura",
                "duration": "05:00", "order": 1, "videoId": null,
                "course": {"courseId": "%s", "title": "Ballet Básico"},
                "module": {"moduleId": "m-1", "title": "Módulo 1"}},
              "navigation": {"previousLesson": null, "nextLesson": %s}
            }
            """;

    private static String lessonBody(String nextLesson) {
        return LESSON_BODY.formatted(LESSON_ID, COURSE_ID, nextLesson);
    }

    private static final String NEXT_LESSON_REF =
            "{\"lessonId\": \"" + NEXT_LESSON_ID + "\", \"title\": \"Giro avanzado\"}";

    private static String progressBody(int position, boolean completed) {
        return "{\"lessonId\":\"%s\",\"positionSeconds\":%d,\"completed\":%s,\"completedAt\":%s}"
                .formatted(LESSON_ID, position, completed, completed ? "\"2026-12-30T10:00:00Z\"" : "null");
    }

    private static void stubJson(MappingBuilder mapping, int status, String body) {
        WIRE_MOCK_SERVER.stubFor(mapping.willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", status < 300 ? "application/json" : "application/problem+json")
                .withBody(body)));
    }

    private static String problem(int status) {
        return "{\"type\":\"about:blank\",\"status\":%d,\"detail\":\"detalle-upstream\",\"code\":\"UPSTREAM_CODE\"}"
                .formatted(status);
    }

    private void stubPlayableLesson(String nextLesson) {
        stubJson(WireMock.get(urlEqualTo("/api/v1/catalog/courses/" + COURSE_ID)), 200, COURSE_DETAIL_BODY);
        stubJson(WireMock.get(urlEqualTo(API_LESSON)), 200, lessonBody(nextLesson));
        stubJson(WireMock.get(urlEqualTo(API_LESSON + "/stream")), 200,
                "{\"stream\": {\"url\": \"" + STREAM_URL + "\", \"expiresAt\": \"2026-01-01T00:00:00Z\"}}");
    }

    private Cookie logIn() throws Exception {
        accessToken = TestAccessTokens.withRole("STUDENT");
        WIRE_MOCK_SERVER.stubFor(WireMock.post(urlEqualTo("/api/v1/auth/login")).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json")
                .withHeader("X-Refresh-Token", "refresh-token-abc")
                .withBody("{\"access_token\": \"%s\", \"token_type\": \"Bearer\", \"expires_in\": 3600}"
                        .formatted(accessToken))));
        return mockMvc.perform(post("/login").param("email", "student@example.com")
                        .param("password", "password123").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getCookie("SESSION");
    }

    private String renderLesson(Cookie session) throws Exception {
        var request = get(LESSON_PAGE);
        if (session != null) {
            request.cookie(session);
        }
        return mainOf(mockMvc.perform(request).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString());
    }

    // --- The lesson page ------------------------------------------------------

    @Test
    @DisplayName("a student who can play the lesson gets the button, the script and the saved start position")
    void playableLessonShowsProgressControls() throws Exception {
        Cookie session = logIn();
        stubPlayableLesson(NEXT_LESSON_REF);
        stubJson(WireMock.get(urlEqualTo(API_PROGRESS)), 200, progressBody(125, false));

        String main = renderLesson(session);

        assertThat(main).contains("Marcar como completada", "/js/lesson-progress", "data-start-seconds=\"125\"",
                "data-progress-url=\"" + POSITION_ROUTE + "\"", "data-csrf-header=\"X-CSRF-TOKEN\"",
                "data-csrf-token=\"", "action=\"" + COMPLETE_ROUTE + "\"", "name=\"_csrf\"");
        assertThat(main).doesNotContain(">Completada<", "autoplay");
        assertThat(main).doesNotContain(accessToken);
        WIRE_MOCK_SERVER.verify(getRequestedFor(urlEqualTo(API_PROGRESS))
                .withHeader("Authorization", equalTo("Bearer " + accessToken)));
    }

    @Test
    @DisplayName("a completed lesson shows «Completada» as text, no button, and the way to the next lesson")
    void completedLessonShowsStateAndNextLesson() throws Exception {
        Cookie session = logIn();
        stubPlayableLesson(NEXT_LESSON_REF);
        stubJson(WireMock.get(urlEqualTo(API_PROGRESS)), 200, progressBody(40, true));

        String main = renderLesson(session);

        assertThat(main).contains(">Completada<", "Ir a la siguiente lección",
                "href=\"/courses/" + COURSE_ID + "/lessons/" + NEXT_LESSON_ID + "\"", "data-start-seconds=\"40\"");
        assertThat(main).doesNotContain("Marcar como completada", "Volver al curso");
    }

    @Test
    @DisplayName("a completed last lesson offers going back to the course")
    void completedLastLessonOffersTheCourse() throws Exception {
        Cookie session = logIn();
        stubPlayableLesson("null");
        stubJson(WireMock.get(urlEqualTo(API_PROGRESS)), 200, progressBody(40, true));

        String main = renderLesson(session);

        assertThat(main).contains(">Completada<", "Volver al curso", "href=\"/courses/" + COURSE_ID + "\"");
        assertThat(main).doesNotContain("Ir a la siguiente lección");
    }

    @Test
    @DisplayName("no saved progress (the API's 404) renders the page starting at 0")
    void noSavedProgressStartsAtZero() throws Exception {
        Cookie session = logIn();
        stubPlayableLesson(NEXT_LESSON_REF);
        stubJson(WireMock.get(urlEqualTo(API_PROGRESS)), 404, problem(404));

        String main = renderLesson(session);

        assertThat(main).contains("data-start-seconds=\"0\"", "Marcar como completada");
    }

    @Test
    @DisplayName("a failing progress read never breaks the lesson and never logs the token or the upstream body")
    void failingProgressReadStillRendersTheLesson(CapturedOutput output) throws Exception {
        Cookie session = logIn();
        stubPlayableLesson(NEXT_LESSON_REF);
        stubJson(WireMock.get(urlEqualTo(API_PROGRESS)), 503, problem(503));

        String main = renderLesson(session);

        assertThat(main).contains(STREAM_URL, "data-start-seconds=\"0\"", "Marcar como completada");
        assertThat(output.getAll()).doesNotContain(accessToken).doesNotContain("detalle-upstream");
    }

    @Test
    @DisplayName("an anonymous visitor of a free lesson gets neither button, script nor start position")
    void anonymousPlayableLessonHasNoProgress() throws Exception {
        stubPlayableLesson(NEXT_LESSON_REF);

        String main = renderLesson(null);

        assertThat(main).contains(STREAM_URL);
        assertThat(main).doesNotContain("Marcar como completada", "lesson-progress", "data-start-seconds",
                "data-csrf-token", "Completada");
        WIRE_MOCK_SERVER.verify(0, getRequestedFor(urlEqualTo(API_PROGRESS)));
    }

    @Test
    @DisplayName("a student without access (the sample) gets neither button, script nor start position")
    void sampleLessonHasNoProgress() throws Exception {
        Cookie session = logIn();
        stubJson(WireMock.get(urlEqualTo("/api/v1/catalog/courses/" + COURSE_ID)), 200, COURSE_DETAIL_BODY);
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo(API_LESSON)).willReturn(aResponse().withStatus(403)));

        String main = renderLesson(session);

        assertThat(main).contains("Esta lección requiere una suscripción activa");
        assertThat(main).doesNotContain("Marcar como completada", "lesson-progress", "data-start-seconds",
                "data-csrf-token", "Completada");
        WIRE_MOCK_SERVER.verify(0, getRequestedFor(urlEqualTo(API_PROGRESS)));
    }

    // --- Marking the lesson completed ------------------------------------------

    @Test
    @DisplayName("completing redirects back to the lesson with a one-time success notice")
    void completeRedirectsWithNotice() throws Exception {
        Cookie session = logIn();
        stubJson(WireMock.post(urlEqualTo(API_COMPLETE)), 200, progressBody(40, true));

        mockMvc.perform(post(COMPLETE_ROUTE).cookie(session).with(csrf()))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(LESSON_PAGE))
                .andExpect(flash().attribute("lessonNotice", "Marcaste la lección como completada."));

        WIRE_MOCK_SERVER.verify(postRequestedFor(urlEqualTo(API_COMPLETE))
                .withHeader("Authorization", equalTo("Bearer " + accessToken)));
        stubPlayableLesson(NEXT_LESSON_REF);
        stubJson(WireMock.get(urlEqualTo(API_PROGRESS)), 200, progressBody(40, true));
        String main = renderLesson(session);
        assertThat(main).contains("role=\"status\"", "Marcaste la lección como completada.", ">Completada<");
        assertThat(renderLesson(session)).doesNotContain("Marcaste la lección como completada.");
    }

    @ParameterizedTest(name = "upstream {0}")
    @ValueSource(ints = {400, 403, 404, 500, 503})
    @DisplayName("a failed completion redirects back with an error notice, no upstream detail")
    void completeFailureRedirectsWithError(int upstreamStatus) throws Exception {
        Cookie session = logIn();
        stubJson(WireMock.post(urlEqualTo(API_COMPLETE)), upstreamStatus, problem(upstreamStatus));

        mockMvc.perform(post(COMPLETE_ROUTE).cookie(session).with(csrf()))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(LESSON_PAGE))
                .andExpect(flash().attribute("lessonError",
                        "No pudimos marcar la lección como completada. Intentá de nuevo."));

        stubPlayableLesson(NEXT_LESSON_REF);
        stubJson(WireMock.get(urlEqualTo(API_PROGRESS)), 200, progressBody(40, false));
        String main = renderLesson(session);
        assertThat(main).contains("role=\"alert\"", "No pudimos marcar la lección como completada.")
                .doesNotContain("detalle-upstream", "UPSTREAM_CODE");
    }

    @Test
    @DisplayName("completing without the CSRF token is refused before any upstream call")
    void completeWithoutCsrfIsForbidden() throws Exception {
        Cookie session = logIn();

        mockMvc.perform(post(COMPLETE_ROUTE).cookie(session)).andExpect(status().isForbidden());

        WIRE_MOCK_SERVER.verify(0, postRequestedFor(urlEqualTo(API_COMPLETE)));
    }

    @Test
    @DisplayName("an anonymous completion goes to the login, never upstream")
    void anonymousCompleteGoesToLogin() throws Exception {
        mockMvc.perform(post(COMPLETE_ROUTE).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        WIRE_MOCK_SERVER.verify(0, postRequestedFor(urlEqualTo(API_COMPLETE)));
    }

    @Test
    @DisplayName("completing a lesson id that is not a UUID is a 404 with no upstream call")
    void completeInvalidIdIsNotFound() throws Exception {
        Cookie session = logIn();

        mockMvc.perform(post("/courses/" + COURSE_ID + "/lessons/not-a-uuid/completar").cookie(session).with(csrf()))
                .andExpect(status().isNotFound());

        WIRE_MOCK_SERVER.verify(0, postRequestedFor(urlMatching("/api/v1/virtual/lessons/.*")));
    }

    // --- Saving the playback position -------------------------------------------

    private MvcResult savePosition(Cookie session, String route, String body) throws Exception {
        return mockMvc.perform(put(route).cookie(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn();
    }

    @Test
    @DisplayName("a valid position answers 204 no-store with no body and reaches the API with the token only")
    void savePositionAnswersNoContent(CapturedOutput output) throws Exception {
        Cookie session = logIn();
        stubJson(WireMock.put(urlEqualTo(API_PROGRESS)), 200, progressBody(125, false));

        MvcResult result = savePosition(session, POSITION_ROUTE, "{\"positionSeconds\": 125}");

        assertThat(result.getResponse().getStatus()).isEqualTo(204);
        assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store");
        assertThat(result.getResponse().getContentAsString()).isEmpty();
        WIRE_MOCK_SERVER.verify(putRequestedFor(urlEqualTo(API_PROGRESS))
                .withHeader("Authorization", equalTo("Bearer " + accessToken))
                .withRequestBody(equalToJson("{\"positionSeconds\":125}")));
        assertThat(output.getAll()).doesNotContain(accessToken);
    }

    @ParameterizedTest(name = "body {0}")
    @ValueSource(strings = {
        "{\"positionSeconds\": -1}", "{\"positionSeconds\": 86401}", "{\"positionSeconds\": 99999999999}",
        "{}", "{\"positionSeconds\": null}", "{\"positionSeconds\": \"diez\"}", "{not json", "null"})
    @DisplayName("an invalid body is a 400 no-store with no body and no upstream call")
    void invalidBodyIsBadRequest(String body) throws Exception {
        Cookie session = logIn();

        MvcResult result = savePosition(session, POSITION_ROUTE, body);

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store");
        assertThat(result.getResponse().getContentAsString()).isEmpty();
        WIRE_MOCK_SERVER.verify(0, putRequestedFor(urlMatching("/api/v1/virtual/lessons/.*")));
    }

    @Test
    @DisplayName("a lesson id that is not a UUID is a 400 with no upstream call")
    void invalidLessonIdIsBadRequest() throws Exception {
        Cookie session = logIn();

        MvcResult result = savePosition(session, "/courses/" + COURSE_ID + "/lessons/lesson-1/progress",
                "{\"positionSeconds\": 10}");

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        WIRE_MOCK_SERVER.verify(0, anyRequestedFor(urlMatching("/api/v1/virtual/lessons/.*")));
    }

    @ParameterizedTest(name = "upstream {0} -> {1}")
    @CsvSource({"400, 422", "401, 422", "403, 403", "404, 404", "500, 503", "503, 503"})
    @DisplayName("an upstream failure answers a bare status, no-store, never the upstream body or the token")
    void upstreamFailureAnswersBareStatus(int upstreamStatus, int expected, CapturedOutput output) throws Exception {
        Cookie session = logIn();
        stubJson(WireMock.put(urlEqualTo(API_PROGRESS)), upstreamStatus, problem(upstreamStatus));

        MvcResult result = savePosition(session, POSITION_ROUTE, "{\"positionSeconds\": 10}");

        assertThat(result.getResponse().getStatus()).isEqualTo(expected);
        assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store");
        assertThat(result.getResponse().getContentAsString()).isEmpty();
        assertThat(output.getAll()).doesNotContain(accessToken).doesNotContain("detalle-upstream");
    }

    @Test
    @DisplayName("saving without the CSRF token is a 403 with no upstream call")
    void saveWithoutCsrfIsForbidden() throws Exception {
        Cookie session = logIn();

        mockMvc.perform(put(POSITION_ROUTE).cookie(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionSeconds\": 10}"))
                .andExpect(status().isForbidden());

        WIRE_MOCK_SERVER.verify(0, putRequestedFor(urlEqualTo(API_PROGRESS)));
    }

    @Test
    @DisplayName("saving without a session never reaches the controller or the API")
    void anonymousSaveNeverReachesTheApi() throws Exception {
        mockMvc.perform(put(POSITION_ROUTE).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionSeconds\": 10}"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        WIRE_MOCK_SERVER.verify(0, putRequestedFor(urlEqualTo(API_PROGRESS)));
    }
}
