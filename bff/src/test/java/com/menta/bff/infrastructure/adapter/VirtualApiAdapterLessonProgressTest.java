package com.menta.bff.infrastructure.adapter;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.menta.bff.application.dto.LessonProgress;
import com.menta.bff.application.port.out.VirtualApiClient;
import com.menta.bff.infrastructure.config.VirtualApiProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * WireMock tests for the lesson-progress calls of {@link VirtualApiAdapter} (#364, US-VIRTUAL-005): save the
 * position, read it back and mark the lesson completed. The token only travels in {@code Authorization}, never a
 * {@code studentId}, and no upstream body ever reaches an exception message.
 */
@WireMockTest
@DisplayName("VirtualApiAdapter lesson progress")
class VirtualApiAdapterLessonProgressTest {

    private static final String LESSON_ID = "0b6f1e9a-3c1d-4f6e-9a7b-2c8d4e5f6a7b";
    private static final String PROGRESS_PATH = "/api/v1/virtual/lessons/" + LESSON_ID + "/progress";
    private static final String COMPLETE_PATH = "/api/v1/virtual/lessons/" + LESSON_ID + "/complete";
    private static final String ACCESS_TOKEN = "eyJhbGciOiJIUzI1NiJ9.progress-token";
    private static final String PROBLEM_BODY =
            "{\"type\":\"about:blank\",\"status\":%d,\"detail\":\"secreto-upstream\",\"code\":\"UPSTREAM_CODE\"}";

    private VirtualApiAdapter adapter;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wmRuntimeInfo) {
        adapter = adapterWithTimeout(wmRuntimeInfo, Duration.ofSeconds(5));
    }

    private static VirtualApiAdapter adapterWithTimeout(WireMockRuntimeInfo wmRuntimeInfo, Duration timeout) {
        VirtualApiProperties properties = new VirtualApiProperties();
        properties.setBaseUrl(wmRuntimeInfo.getHttpBaseUrl());
        properties.setTimeout(timeout);
        return new VirtualApiAdapter(WebClient.builder().baseUrl(wmRuntimeInfo.getHttpBaseUrl()).build(), properties);
    }

    private static String progressBody(int position, boolean completed, String completedAt) {
        return "{\"lessonId\":\"%s\",\"positionSeconds\":%d,\"completed\":%s,\"completedAt\":%s}".formatted(
                LESSON_ID, position, completed, completedAt == null ? "null" : "\"" + completedAt + "\"");
    }

    private static void stubJson(MappingBuilder mapping, int status, String body) {
        stubFor(mapping.willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", status < 300 ? "application/json" : "application/problem+json")
                .withBody(body)));
    }

    private static void assertNoLeak(Throwable thrown) {
        assertThat(thrown.getMessage()).doesNotContain("secreto-upstream", "UPSTREAM_CODE", ACCESS_TOKEN);
    }

    @Nested
    @DisplayName("saveLessonProgress")
    class Save {

        @Test
        @DisplayName("PUTs {\"positionSeconds\": n} with the Bearer token only and maps the 200 body")
        void savesThePosition() {
            stubJson(put(urlEqualTo(PROGRESS_PATH)), 200, progressBody(125, false, null));

            LessonProgress progress = adapter.saveLessonProgress(LESSON_ID, 125, ACCESS_TOKEN);

            assertThat(progress).isEqualTo(new LessonProgress(LESSON_ID, 125, false, null));
            verify(putRequestedFor(urlEqualTo(PROGRESS_PATH))
                    .withHeader("Authorization", equalTo("Bearer " + ACCESS_TOKEN))
                    .withHeader("Content-Type", equalTo("application/json"))
                    .withRequestBody(equalToJson("{\"positionSeconds\":125}", false, false)));
        }

        @Test
        @DisplayName("never sends a studentId: the body carries the position and nothing else")
        void neverSendsAStudentId() {
            stubJson(put(urlEqualTo(PROGRESS_PATH)), 200, progressBody(30, false, null));

            adapter.saveLessonProgress(LESSON_ID, 30, ACCESS_TOKEN);

            verify(putRequestedFor(urlEqualTo(PROGRESS_PATH))
                    .withRequestBody(equalToJson("{\"positionSeconds\":30}"))
                    .withQueryParam("studentId", absent()));
        }

        @Test
        @DisplayName("a 400 (position out of the lesson's range) is a RejectedException carrying only the status")
        void badRequestIsRejected() {
            stubJson(put(urlEqualTo(PROGRESS_PATH)), 400, PROBLEM_BODY.formatted(400));

            assertThatThrownBy(() -> adapter.saveLessonProgress(LESSON_ID, 9999, ACCESS_TOKEN))
                    .isInstanceOfSatisfying(VirtualApiClient.RejectedException.class, e -> {
                        assertThat(e.getStatus()).isEqualTo(400);
                        assertNoLeak(e);
                    });
        }

        @Test
        @DisplayName("a 401 is a RejectedException with status 401")
        void unauthorizedIsRejected() {
            stubJson(put(urlEqualTo(PROGRESS_PATH)), 401, PROBLEM_BODY.formatted(401));

            assertThatThrownBy(() -> adapter.saveLessonProgress(LESSON_ID, 10, ACCESS_TOKEN))
                    .isInstanceOfSatisfying(VirtualApiClient.RejectedException.class,
                            e -> assertThat(e.getStatus()).isEqualTo(401));
        }

        @Test
        @DisplayName("a 403 (subscription required) is a ForbiddenException")
        void forbidden() {
            stubJson(put(urlEqualTo(PROGRESS_PATH)), 403, PROBLEM_BODY.formatted(403));

            assertThatThrownBy(() -> adapter.saveLessonProgress(LESSON_ID, 10, ACCESS_TOKEN))
                    .isInstanceOf(VirtualApiClient.ForbiddenException.class)
                    .satisfies(VirtualApiAdapterLessonProgressTest::assertNoLeak);
        }

        @Test
        @DisplayName("a 404 (missing lesson) is a NotFoundException")
        void notFound() {
            stubJson(put(urlEqualTo(PROGRESS_PATH)), 404, PROBLEM_BODY.formatted(404));

            assertThatThrownBy(() -> adapter.saveLessonProgress(LESSON_ID, 10, ACCESS_TOKEN))
                    .isInstanceOf(VirtualApiClient.NotFoundException.class)
                    .satisfies(VirtualApiAdapterLessonProgressTest::assertNoLeak);
        }

        @ParameterizedTest(name = "upstream {0}")
        @ValueSource(ints = {500, 502, 503})
        @DisplayName("a 5xx is a ServiceUnavailableException")
        void serverErrors(int status) {
            stubJson(put(urlEqualTo(PROGRESS_PATH)), status, PROBLEM_BODY.formatted(status));

            assertThatThrownBy(() -> adapter.saveLessonProgress(LESSON_ID, 10, ACCESS_TOKEN))
                    .isInstanceOf(VirtualApiClient.ServiceUnavailableException.class)
                    .satisfies(VirtualApiAdapterLessonProgressTest::assertNoLeak);
        }

        @Test
        @DisplayName("an unreadable 200 body is a ServiceUnavailableException")
        void unreadableBody() {
            stubJson(put(urlEqualTo(PROGRESS_PATH)), 200, "{not json");

            assertThatThrownBy(() -> adapter.saveLessonProgress(LESSON_ID, 10, ACCESS_TOKEN))
                    .isInstanceOf(VirtualApiClient.ServiceUnavailableException.class);
        }

        @Test
        @DisplayName("an empty 200 body is a ServiceUnavailableException")
        void emptyBody() {
            stubFor(put(urlEqualTo(PROGRESS_PATH)).willReturn(aResponse().withStatus(200)));

            assertThatThrownBy(() -> adapter.saveLessonProgress(LESSON_ID, 10, ACCESS_TOKEN))
                    .isInstanceOf(VirtualApiClient.ServiceUnavailableException.class);
        }

        @Test
        @DisplayName("a 200 body without the position is incomplete: ServiceUnavailableException")
        void incompleteBody() {
            stubJson(put(urlEqualTo(PROGRESS_PATH)), 200, "{\"lessonId\":\"" + LESSON_ID + "\",\"completed\":false}");

            assertThatThrownBy(() -> adapter.saveLessonProgress(LESSON_ID, 10, ACCESS_TOKEN))
                    .isInstanceOf(VirtualApiClient.ServiceUnavailableException.class);
        }

        @Test
        @DisplayName("a slow answer fails closed once the configured timeout elapses")
        void timeout(WireMockRuntimeInfo wmRuntimeInfo) {
            VirtualApiAdapter impatient = adapterWithTimeout(wmRuntimeInfo, Duration.ofMillis(100));
            stubFor(put(urlEqualTo(PROGRESS_PATH)).willReturn(aResponse().withStatus(200)
                    .withHeader("Content-Type", "application/json").withBody(progressBody(10, false, null))
                    .withFixedDelay(1000)));

            assertThatThrownBy(() -> impatient.saveLessonProgress(LESSON_ID, 10, ACCESS_TOKEN))
                    .isInstanceOf(VirtualApiClient.ServiceUnavailableException.class)
                    .satisfies(VirtualApiAdapterLessonProgressTest::assertNoLeak);
        }

        @Test
        @DisplayName("an unreachable upstream is a ServiceUnavailableException")
        void unreachable() {
            VirtualApiProperties properties = new VirtualApiProperties();
            properties.setTimeout(Duration.ofSeconds(2));
            VirtualApiAdapter offline =
                    new VirtualApiAdapter(WebClient.builder().baseUrl("http://localhost:1").build(), properties);

            assertThatThrownBy(() -> offline.saveLessonProgress(LESSON_ID, 10, ACCESS_TOKEN))
                    .isInstanceOf(VirtualApiClient.ServiceUnavailableException.class)
                    .satisfies(VirtualApiAdapterLessonProgressTest::assertNoLeak);
        }

        @Test
        @DisplayName("a null token is refused before any call")
        void nullToken() {
            assertThatThrownBy(() -> adapter.saveLessonProgress(LESSON_ID, 10, null))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("getLessonProgress")
    class Read {

        @Test
        @DisplayName("GETs with the Bearer token and maps the saved position and completion")
        void readsTheProgress() {
            stubJson(get(urlEqualTo(PROGRESS_PATH)), 200, progressBody(300, true, "2026-12-30T10:15:30Z"));

            Optional<LessonProgress> progress = adapter.getLessonProgress(LESSON_ID, ACCESS_TOKEN);

            assertThat(progress).contains(
                    new LessonProgress(LESSON_ID, 300, true, Instant.parse("2026-12-30T10:15:30Z")));
            verify(getRequestedFor(urlEqualTo(PROGRESS_PATH))
                    .withHeader("Authorization", equalTo("Bearer " + ACCESS_TOKEN)));
        }

        @Test
        @DisplayName("a 404 means there is no progress to resume: empty, not an error")
        void notFoundIsNoProgress() {
            stubJson(get(urlEqualTo(PROGRESS_PATH)), 404, PROBLEM_BODY.formatted(404));

            assertThat(adapter.getLessonProgress(LESSON_ID, ACCESS_TOKEN)).isEmpty();
        }

        @Test
        @DisplayName("a 403 is a ForbiddenException")
        void forbidden() {
            stubJson(get(urlEqualTo(PROGRESS_PATH)), 403, PROBLEM_BODY.formatted(403));

            assertThatThrownBy(() -> adapter.getLessonProgress(LESSON_ID, ACCESS_TOKEN))
                    .isInstanceOf(VirtualApiClient.ForbiddenException.class);
        }

        @Test
        @DisplayName("a 503 is a ServiceUnavailableException")
        void unavailable() {
            stubJson(get(urlEqualTo(PROGRESS_PATH)), 503, PROBLEM_BODY.formatted(503));

            assertThatThrownBy(() -> adapter.getLessonProgress(LESSON_ID, ACCESS_TOKEN))
                    .isInstanceOf(VirtualApiClient.ServiceUnavailableException.class)
                    .satisfies(VirtualApiAdapterLessonProgressTest::assertNoLeak);
        }

        @Test
        @DisplayName("an unreadable body is a ServiceUnavailableException")
        void unreadable() {
            stubJson(get(urlEqualTo(PROGRESS_PATH)), 200, "[]");

            assertThatThrownBy(() -> adapter.getLessonProgress(LESSON_ID, ACCESS_TOKEN))
                    .isInstanceOf(VirtualApiClient.ServiceUnavailableException.class);
        }
    }

    @Nested
    @DisplayName("completeLesson")
    class Complete {

        @Test
        @DisplayName("POSTs to /complete with the Bearer token and no body, and maps the completion")
        void completes() {
            stubJson(post(urlEqualTo(COMPLETE_PATH)), 200, progressBody(42, true, "2026-12-31T09:00:00Z"));

            LessonProgress progress = adapter.completeLesson(LESSON_ID, ACCESS_TOKEN);

            assertThat(progress.completed()).isTrue();
            assertThat(progress.positionSeconds()).isEqualTo(42);
            verify(postRequestedFor(urlEqualTo(COMPLETE_PATH))
                    .withHeader("Authorization", equalTo("Bearer " + ACCESS_TOKEN))
                    .withRequestBody(absent()));
        }

        @Test
        @DisplayName("is idempotent: completing twice answers the same completion both times")
        void idempotent() {
            stubJson(post(urlEqualTo(COMPLETE_PATH)), 200, progressBody(42, true, "2026-12-31T09:00:00Z"));

            LessonProgress first = adapter.completeLesson(LESSON_ID, ACCESS_TOKEN);
            LessonProgress second = adapter.completeLesson(LESSON_ID, ACCESS_TOKEN);

            assertThat(second).isEqualTo(first);
            verify(2, postRequestedFor(urlEqualTo(COMPLETE_PATH)));
        }

        @Test
        @DisplayName("a 403 is a ForbiddenException, a 404 a NotFoundException, a 5xx a ServiceUnavailableException")
        void errors() {
            assertCompleteFails(403, VirtualApiClient.ForbiddenException.class);
            assertCompleteFails(404, VirtualApiClient.NotFoundException.class);
            assertCompleteFails(500, VirtualApiClient.ServiceUnavailableException.class);
            assertCompleteFails(400, VirtualApiClient.RejectedException.class);
        }

        private void assertCompleteFails(int status, Class<? extends RuntimeException> expected) {
            stubJson(post(urlEqualTo(COMPLETE_PATH)), status, PROBLEM_BODY.formatted(status));
            Supplier<LessonProgress> call = () -> adapter.completeLesson(LESSON_ID, ACCESS_TOKEN);

            assertThatThrownBy(call::get).isInstanceOf(expected)
                    .satisfies(VirtualApiAdapterLessonProgressTest::assertNoLeak);
        }
    }
}
