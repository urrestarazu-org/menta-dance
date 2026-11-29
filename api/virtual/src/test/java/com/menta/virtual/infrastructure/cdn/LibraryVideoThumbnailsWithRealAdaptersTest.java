package com.menta.virtual.infrastructure.cdn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import com.menta.virtual.application.dto.LibraryVideoOrder;
import com.menta.virtual.application.dto.ManagedVideo;
import com.menta.virtual.application.dto.ManagedVideoPage;
import com.menta.virtual.application.dto.VideoLibraryQuery;
import com.menta.virtual.application.port.out.VirtualCourseRepository;
import com.menta.virtual.application.port.out.VirtualLessonRepository;
import com.menta.virtual.application.port.out.VirtualModuleRepository;
import com.menta.virtual.application.usecase.ListLibraryVideosUseCaseImpl;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The management listing (#868) wired to the real {@link BunnyStreamVideoLibrary} (against a local fake HTTP server,
 * no network) and the real {@link TokenAuthBunnyNetSignatureService}: the thumbnail Bunny reports, unsigned and with
 * the pull zone host of its own, comes out signed for the configured host, and nothing secret reaches a log line.
 */
class LibraryVideoThumbnailsWithRealAdaptersTest {

    private static final String GUID = "11111111-2222-3333-4444-555555555555";
    private static final String OTHER = "99999999-8888-7777-6666-555555555555";
    private static final String SECURITY_KEY = "thumbnails-security-key-never-in-output";
    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private static String listJson(String firstThumbnail, String secondThumbnail) {
        return "{\"totalItems\":2,\"currentPage\":1,\"itemsPerPage\":1000,\"items\":["
            + video(GUID, firstThumbnail) + "," + video(OTHER, secondThumbnail) + "]}";
    }

    private static String video(String guid, String thumbnail) {
        return "{\"guid\":\"" + guid + "\",\"title\":\"Tango\",\"status\":4,\"length\":125,"
            + "\"thumbnailUrl\":" + thumbnail + ",\"hasMP4Fallback\":true,\"availableResolutions\":\"720p\"}";
    }

    private ListLibraryVideosUseCaseImpl useCaseWhereBunnyListed(String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        BunnyNetProperties properties = new BunnyNetProperties();
        properties.setPullZoneHostname("vz-test.b-cdn.net");
        properties.setVideoLibraryId("4242");
        properties.setSecurityKey(SECURITY_KEY);
        properties.setApiKey("thumbnails-library-api-key");
        properties.setApiBaseUrl("http://localhost:" + server.getAddress().getPort());
        properties.setApiConnectTimeoutMs(500);
        properties.setApiReadTimeoutMs(500);
        VirtualLessonRepository lessons = mock(VirtualLessonRepository.class);
        when(lessons.findAllWithVideo()).thenReturn(List.of());
        return new ListLibraryVideosUseCaseImpl(
            new BunnyStreamVideoLibrary(properties), mock(VirtualCourseRepository.class),
            mock(VirtualModuleRepository.class), lessons, new TokenAuthBunnyNetSignatureService(properties),
            () -> NOW
        );
    }

    private static ManagedVideoPage listAsAdmin(ListLibraryVideosUseCaseImpl useCase) {
        return useCase.list(new VideoLibraryQuery(0, 20, null, LibraryVideoOrder.DATE), UUID.randomUUID(), true);
    }

    @Test
    @DisplayName("la miniatura sin firmar de Bunny sale firmada con el host configurado y vence en una hora")
    void the_unsigned_thumbnail_bunny_reports_comes_out_signed_for_the_configured_host() throws IOException {
        ListLibraryVideosUseCaseImpl useCase = useCaseWhereBunnyListed(listJson(
            "\"https://vz-bunny-own.b-cdn.net/" + GUID + "/thumbnail.jpg\"",
            "\"https://evil.example/anything/else/thumbnail_2.jpg\""));

        ManagedVideoPage page = listAsAdmin(useCase);

        long expires = NOW.plusSeconds(3600).getEpochSecond();
        assertThat(page.items()).extracting(item -> item.video().thumbnailUrl()).containsExactly(
            thumbnailOf(GUID, "thumbnail.jpg", expires), thumbnailOf(OTHER, "thumbnail_2.jpg", expires));
        assertThat(page.items()).extracting(item -> item.video().thumbnailUrl())
            .allSatisfy(url -> assertThat(url).doesNotContain("vz-bunny-own").doesNotContain("evil.example"));
    }

    @Test
    @DisplayName("una miniatura null o ilegible queda en null y el resto de la página se devuelve")
    void a_null_or_unusable_thumbnail_is_null_and_the_page_is_still_returned() throws IOException {
        ListLibraryVideosUseCaseImpl useCase = useCaseWhereBunnyListed(listJson("null", "\"https://cdn/\""));

        ManagedVideoPage page = listAsAdmin(useCase);

        assertThat(page.items()).extracting(ManagedVideo::videoId).containsExactly(GUID, OTHER);
        assertThat(page.items()).extracting(item -> item.video().thumbnailUrl()).containsExactly(null, null);
    }

    @Test
    @DisplayName("ni las URL firmadas, ni los tokens, ni las claves aparecen en un log, y no hay un INFO por miniatura")
    void signing_thumbnails_logs_no_url_no_token_no_key_and_no_info_line_per_thumbnail() throws IOException {
        ListLibraryVideosUseCaseImpl useCase = useCaseWhereBunnyListed(listJson(
            "\"https://vz-bunny-own.b-cdn.net/" + GUID + "/thumbnail.jpg\"",
            "\"https://vz-bunny-own.b-cdn.net/" + OTHER + "/thumbnail.jpg\""));

        try (CapturedLogs logs = CapturedLogs.of(org.slf4j.Logger.ROOT_LOGGER_NAME)) {
            ManagedVideoPage page = listAsAdmin(useCase);

            String signed = page.items().get(0).video().thumbnailUrl();
            assertThat(signed).contains("?token=HS256-");
            assertThat(logs.messages(Level.INFO)).noneMatch(message -> message.contains("Bunny.net signed URL"));
            assertThat(logs.text())
                .doesNotContain(signed)
                .doesNotContain("token=")
                .doesNotContain("HS256")
                .doesNotContain("https://vz-test.b-cdn.net")
                .doesNotContain(SECURITY_KEY)
                .doesNotContain("thumbnails-library-api-key");
        }
    }

    /** The URL the CDN expects, built by hand from the official token vector function (not by the adapter). */
    private static String thumbnailOf(String guid, String file, long expires) {
        return "https://vz-test.b-cdn.net/" + guid + "/" + file + "?token="
            + TokenAuthBunnyNetSignatureService.token(SECURITY_KEY, "/" + guid + "/" + file, expires)
            + "&expires=" + expires;
    }
}
