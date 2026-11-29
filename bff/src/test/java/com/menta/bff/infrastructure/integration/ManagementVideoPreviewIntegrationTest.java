package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.menta.bff.infrastructure.integration.HtmlSections.mainOf;
import static com.menta.bff.infrastructure.integration.VideoApiFixtures.API;
import static com.menta.bff.infrastructure.integration.VideoApiFixtures.CDN_TOKEN;
import static com.menta.bff.infrastructure.integration.VideoApiFixtures.SECRET;
import static com.menta.bff.infrastructure.integration.VideoApiFixtures.SIGNED_URL;
import static com.menta.bff.infrastructure.integration.VideoApiFixtures.VIDEO_ID;
import static com.menta.bff.infrastructure.integration.VideoApiFixtures.problem;
import static com.menta.bff.infrastructure.integration.VideoApiFixtures.stream;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.http.Fault;
import jakarta.servlet.http.Cookie;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The preview of a video of the library (#865): {@code GET /gestion/videos/{videoId}/ver} for the administrator and the
 * instructor. The signed URL of the API carries the CDN token, so besides what the page says these cases prove where
 * the URL goes (only the {@code src} of the player, once) and where it never goes (logs, errors, other pages). Each
 * case logs in for real against the stubbed APIs.
 */
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Management video preview Integration Tests")
class ManagementVideoPreviewIntegrationTest extends BaseIntegrationTest {

    private static final String URL = "/gestion/videos/" + VIDEO_ID + "/ver";
    private static final String STREAM_API = API + "/" + VIDEO_ID + "/stream";
    private static final String SRC = SIGNED_URL.replace("&", "&amp;");
    private static final String LIBRARY_DOWN = "La biblioteca de videos no está disponible en este momento. "
            + "Intentá de nuevo en unos minutos.";
    private static final String NOT_PLAYABLE = "Este video todavía no se puede reproducir. Puede estar procesándose, "
            + "esperando el archivo o tener un problema; probá de nuevo más tarde.";
    private static final Pattern VIDEO_TAG = Pattern.compile("<video[^>]*>");

    private Cookie logIn(String role) throws Exception {
        return VideoApiFixtures.logIn(mockMvc, WIRE_MOCK_SERVER, role);
    }

    private static void stubStream(int status, String body) {
        VideoApiFixtures.stub(WIRE_MOCK_SERVER, "GET", STREAM_API, status, body);
    }

    private MockHttpServletResponse open(String role) throws Exception {
        return mockMvc.perform(get(URL).cookie(logIn(role))).andReturn().getResponse();
    }

    /** The whole page after checking what no screen of these may leak or cache. */
    private static String page(MockHttpServletResponse response) throws Exception {
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        String html = response.getContentAsString();
        assertThat(html).doesNotContain("/api/v1").doesNotContain(SECRET);
        return html;
    }

    private static String videoTag(String html) {
        Matcher matcher = VIDEO_TAG.matcher(mainOf(html));
        assertThat(matcher.find()).as("a <video> tag in the page").isTrue();
        return matcher.group();
    }

    private static int count(String text, String part) {
        return text.split(Pattern.quote(part), -1).length - 1;
    }

    // ---- the page ----

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR"})
    @DisplayName("the preview is a native player on the signed URL, without autoplay or subtitles, for both roles")
    void preview(String role) throws Exception {
        stubStream(200, stream(SIGNED_URL, "Abrazo básico"));

        MockHttpServletResponse response = open(role);
        String html = page(response);
        String main = mainOf(html);
        String tag = videoTag(html);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(main).containsPattern("<h1[^>]*>\\s*Abrazo básico\\s*</h1>")
                .containsPattern("<div class=\"aspect-video w-full overflow-hidden rounded-xl bg-brand-deep\">"
                        + "\\s*<video")
                .containsPattern("<a[^>]*href=\"/gestion/videos\"[^>]*>Volver a los videos</a>")
                .contains("No se puede reproducir este video en tu navegador")
                .doesNotContain("autoplay").doesNotContain("<track");
        assertThat(tag).contains(" controls").contains("preload=\"metadata\"").contains("src=\"" + SRC + "\"")
                .contains("aria-label=\"Video: Abrazo básico\"").doesNotContain("autoplay");
        WIRE_MOCK_SERVER.verify(1, getRequestedFor(urlEqualTo(STREAM_API))
                .withHeader("Authorization", equalTo("Bearer " + TestAccessTokens.withRole(role))));
        WIRE_MOCK_SERVER.verify(1, anyRequestedFor(urlPathMatching(API + ".*")));
    }

    @Test
    @DisplayName("the signed URL appears exactly once in the whole page: in the src of the player, nowhere else")
    void theSignedUrlAppearsOnce() throws Exception {
        stubStream(200, stream(SIGNED_URL, "Abrazo"));

        String html = page(open("ADMIN"));

        assertThat(count(html, CDN_TOKEN)).isEqualTo(1);
        assertThat(count(html, "b-cdn.net")).isEqualTo(1);
        assertThat(videoTag(html)).contains(CDN_TOKEN);
    }

    @Test
    @DisplayName("the title is escaped in the heading and in the label of the player")
    void titleIsEscaped() throws Exception {
        stubStream(200, stream(SIGNED_URL, "<script>alert(1)</script> \"x\" 'y' & más"));

        String html = page(open("INSTRUCTOR"));
        String main = mainOf(html);

        assertThat(main).doesNotContain("<script>alert(1)</script>")
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .containsPattern("aria-label=\"Video: &lt;script&gt;alert\\(1\\)&lt;/script&gt; &quot;x&quot; "
                        + "(&#39;|&apos;)y(&#39;|&apos;) &amp; más\"");
        assertThat(videoTag(html)).doesNotContain("<script>");
    }

    @Test
    @DisplayName("an answer without a title is a preview of 'Sin título'")
    void withoutTitle() throws Exception {
        stubStream(200, stream(SIGNED_URL, null));

        String html = page(open("ADMIN"));

        assertThat(mainOf(html)).containsPattern("<h1[^>]*>\\s*Sin título\\s*</h1>");
        assertThat(videoTag(html)).contains("aria-label=\"Video: Sin título\"");
    }

    // ---- refusals and failures ----

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of(404, "VIDEO_NOT_FOUND", 404, "No encontramos el video."),
                Arguments.of(409, "VIDEO_NOT_PLAYABLE", 409, NOT_PLAYABLE),
                Arguments.of(403, "ACCESS_DENIED", 403, "No podés gestionar los videos."),
                Arguments.of(403, "VIDEO_NOT_OWNED", 403, "No podés gestionar este video."),
                Arguments.of(503, "VIDEO_LIBRARY_UNAVAILABLE", 503, LIBRARY_DOWN),
                Arguments.of(400, "INVALID_REQUEST", 503, LIBRARY_DOWN),
                Arguments.of(409, "VIDEO_IN_USE", 503, LIBRARY_DOWN),
                Arguments.of(401, "OTHER", 503, LIBRARY_DOWN),
                Arguments.of(429, "OTHER", 503, LIBRARY_DOWN),
                Arguments.of(500, "OTHER", 503, LIBRARY_DOWN));
    }

    @ParameterizedTest(name = "API {0} {1} -> page {2}")
    @MethodSource("refusals")
    @DisplayName("every refusal is worded from its code, with a link back and never the API's detail or a player")
    void refused(int apiStatus, String code, int pageStatus, String message) throws Exception {
        stubStream(apiStatus, problem(apiStatus, code));

        MockHttpServletResponse response = open("INSTRUCTOR");
        String main = mainOf(page(response));

        assertThat(response.getStatus()).isEqualTo(pageStatus);
        assertThat(main).contains(message).contains("Volver a los videos").doesNotContain("<video")
                .doesNotContain(code);
    }

    @Test
    @DisplayName("a video that cannot be played says so in a generic text, whatever reason the API's detail gave")
    void notPlayableIsGeneric() throws Exception {
        stubStream(409, "{\"status\":409,\"code\":\"VIDEO_NOT_PLAYABLE\",\"detail\":\"" + SECRET + " procesando\"}");

        MockHttpServletResponse response = open("ADMIN");
        String main = mainOf(page(response));

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(main).contains(NOT_PLAYABLE).doesNotContain("procesando\"").doesNotContain("<video");
    }

    static Stream<Arguments> unusableAnswers() {
        return Stream.of(
                Arguments.of("an http URL", stream("http://vz-1.b-cdn.net/a/play.mp4?token=" + CDN_TOKEN, "Abrazo")),
                Arguments.of("no URL", stream(null, "Abrazo")),
                Arguments.of("a blank URL", stream("  ", "Abrazo")),
                Arguments.of("not JSON", "<html>oops</html>"),
                Arguments.of("an empty object", "{}"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unusableAnswers")
    @DisplayName("a 200 without a usable https URL is the library-down page: nothing is rendered as a player")
    void unusableAnswer(String name, String body) throws Exception {
        stubStream(200, body);

        MockHttpServletResponse response = open("ADMIN");
        String html = page(response);

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(mainOf(html)).contains(LIBRARY_DOWN).doesNotContain("<video");
        assertThat(html).doesNotContain(CDN_TOKEN).doesNotContain("b-cdn.net");
    }

    @Test
    @DisplayName("a library that drops the connection is the library-down page")
    void connectionDropped() throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlPathEqualTo(STREAM_API))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        MockHttpServletResponse response = open("ADMIN");

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(mainOf(page(response))).contains(LIBRARY_DOWN).doesNotContain("<video");
    }

    @Test
    @DisplayName("an id that is not a simple identifier is a 404 without calling the API")
    void invalidId() throws Exception {
        MockHttpServletResponse response = mockMvc.perform(get("/gestion/videos/a.b/ver")
                .cookie(logIn("ADMIN"))).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(mainOf(page(response))).contains("No encontramos el video.").doesNotContain("<video");
        WIRE_MOCK_SERVER.verify(0, anyRequestedFor(urlPathMatching(API + ".*")));
    }

    // ---- the signed URL never reaches a log ----

    @Test
    @DisplayName("the token of the signed URL is never logged, on a success or on a failure that has it in the body")
    void theTokenIsNeverLogged(CapturedOutput output) throws Exception {
        stubStream(200, stream(SIGNED_URL, "Abrazo"));
        open("ADMIN");
        stubStream(200, stream("http://vz-1.b-cdn.net/a/play.mp4?token=" + CDN_TOKEN, "Abrazo"));
        open("ADMIN");
        stubStream(200, "{\"stream\":\"" + SIGNED_URL + "\"}");
        open("ADMIN");
        stubStream(409, "{\"code\":\"VIDEO_NOT_PLAYABLE\",\"detail\":\"" + SIGNED_URL + "\"}");
        open("ADMIN");

        assertThat(output.getAll()).contains("Video library unavailable while previewing")
                .doesNotContain(CDN_TOKEN).doesNotContain("b-cdn.net").doesNotContain(SECRET);
    }

    // ---- access ----

    @ParameterizedTest(name = "{0} is refused")
    @ValueSource(strings = {"RECEPTIONIST", "STUDENT"})
    @DisplayName("every other role gets a 403 and the API is never asked")
    void otherRolesAreRefused(String role) throws Exception {
        stubStream(200, stream(SIGNED_URL, "Abrazo"));

        mockMvc.perform(get(URL).cookie(logIn(role))).andExpect(status().isForbidden());

        WIRE_MOCK_SERVER.verify(0, anyRequestedFor(urlPathMatching(API + ".*")));
    }

    @Test
    @DisplayName("an anonymous visitor goes to the login page and the API is never asked")
    void anonymousGoesToLogin() throws Exception {
        mockMvc.perform(get(URL)).andExpect(redirectedUrlPattern("**/login"));

        WIRE_MOCK_SERVER.verify(0, anyRequestedFor(urlPathMatching(API + ".*")));
    }
}
