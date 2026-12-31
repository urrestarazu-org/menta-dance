package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.LessonProgress;
import com.menta.bff.application.port.out.VirtualApiClient;
import com.menta.bff.application.usecase.CompleteLessonUseCase.Outcome;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("CompleteLessonUseCase")
class CompleteLessonUseCaseImplTest {

    private static final String LESSON_ID = "0b6f1e9a-3c1d-4f6e-9a7b-2c8d4e5f6a7b";
    private static final String TOKEN = "token-abc";

    @Mock
    private VirtualApiClient virtualApiClient;

    private CompleteLessonUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new CompleteLessonUseCaseImpl(virtualApiClient);
    }

    @Test
    @DisplayName("completes the lesson with the normalized id and the caller's token")
    void completes() {
        when(virtualApiClient.completeLesson(LESSON_ID, TOKEN))
                .thenReturn(new LessonProgress(LESSON_ID, 0, true, Instant.parse("2026-12-31T09:00:00Z")));

        assertThat(useCase.execute(LESSON_ID.toUpperCase(), TOKEN)).isEqualTo(Outcome.COMPLETED);

        verify(virtualApiClient).completeLesson(LESSON_ID, TOKEN);
    }

    @ParameterizedTest(name = "lesson id \"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"lesson-1", "not-a-uuid"})
    @DisplayName("an id that is not a UUID is INVALID and never reaches the API")
    void invalidId(String lessonId) {
        assertThat(useCase.execute(lessonId, TOKEN)).isEqualTo(Outcome.INVALID);

        verify(virtualApiClient, never()).completeLesson(anyString(), anyString());
    }

    @ParameterizedTest(name = "token \"{0}\"")
    @NullAndEmptySource
    @DisplayName("without an access token it FAILS without calling the API")
    void withoutToken(String token) {
        assertThat(useCase.execute(LESSON_ID, token)).isEqualTo(Outcome.FAILED);

        verify(virtualApiClient, never()).completeLesson(anyString(), anyString());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("upstreamFailures")
    @DisplayName("any upstream failure is FAILED, never thrown")
    void upstreamFailure(RuntimeException failure) {
        when(virtualApiClient.completeLesson(LESSON_ID, TOKEN)).thenThrow(failure);

        assertThat(useCase.execute(LESSON_ID, TOKEN)).isEqualTo(Outcome.FAILED);
    }

    private static Stream<RuntimeException> upstreamFailures() {
        return Stream.of(
                new VirtualApiClient.NotFoundException("Lesson completion not found: 404"),
                new VirtualApiClient.ForbiddenException("Forbidden: 403"),
                new VirtualApiClient.RejectedException("Lesson completion rejected: 401", 401),
                new VirtualApiClient.ServiceUnavailableException("Virtual API unavailable"),
                new IllegalStateException("unexpected"));
    }
}
