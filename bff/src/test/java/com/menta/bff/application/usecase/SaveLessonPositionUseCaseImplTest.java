package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.LessonProgress;
import com.menta.bff.application.port.out.VirtualApiClient;
import com.menta.bff.application.usecase.SaveLessonPositionUseCase.Outcome;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("SaveLessonPositionUseCase")
class SaveLessonPositionUseCaseImplTest {

    private static final String LESSON_ID = "0b6f1e9a-3c1d-4f6e-9a7b-2c8d4e5f6a7b";
    private static final String TOKEN = "token-abc";

    @Mock
    private VirtualApiClient virtualApiClient;

    private SaveLessonPositionUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new SaveLessonPositionUseCaseImpl(virtualApiClient);
    }

    @Test
    @DisplayName("forwards a valid position with the normalized lesson id and the caller's token")
    void savesAValidPosition() {
        when(virtualApiClient.saveLessonProgress(LESSON_ID, 125, TOKEN))
                .thenReturn(new LessonProgress(LESSON_ID, 125, false, null));

        assertThat(useCase.execute(" " + LESSON_ID.toUpperCase() + " ", 125, TOKEN)).isEqualTo(Outcome.SAVED);

        verify(virtualApiClient).saveLessonProgress(LESSON_ID, 125, TOKEN);
    }

    @ParameterizedTest(name = "position {0}")
    @ValueSource(ints = {0, 1, SaveLessonPositionUseCase.MAX_POSITION_SECONDS})
    @DisplayName("accepts the bounds of the range")
    void acceptsTheBounds(int position) {
        when(virtualApiClient.saveLessonProgress(LESSON_ID, position, TOKEN))
                .thenReturn(new LessonProgress(LESSON_ID, position, false, null));

        assertThat(useCase.execute(LESSON_ID, position, TOKEN)).isEqualTo(Outcome.SAVED);
    }

    @ParameterizedTest(name = "position {0}")
    @ValueSource(ints = {-1, Integer.MIN_VALUE, SaveLessonPositionUseCase.MAX_POSITION_SECONDS + 1, Integer.MAX_VALUE})
    @DisplayName("refuses a position outside 0..24 h without calling the API")
    void refusesOutOfRange(int position) {
        assertThat(useCase.execute(LESSON_ID, position, TOKEN)).isEqualTo(Outcome.INVALID);

        verify(virtualApiClient, never()).saveLessonProgress(anyString(), anyInt(), anyString());
    }

    @Test
    @DisplayName("refuses a missing position without calling the API")
    void refusesMissingPosition() {
        assertThat(useCase.execute(LESSON_ID, null, TOKEN)).isEqualTo(Outcome.INVALID);

        verify(virtualApiClient, never()).saveLessonProgress(anyString(), anyInt(), anyString());
    }

    @ParameterizedTest(name = "lesson id \"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"lesson-1", "../admin", "0b6f1e9a-3c1d-4f6e-9a7b-2c8d4e5f6a7"})
    @DisplayName("refuses a lesson id that is not a UUID without calling the API")
    void refusesInvalidLessonId(String lessonId) {
        assertThat(useCase.execute(lessonId, 10, TOKEN)).isEqualTo(Outcome.INVALID);

        verify(virtualApiClient, never()).saveLessonProgress(anyString(), anyInt(), anyString());
    }

    @ParameterizedTest(name = "token \"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    @DisplayName("refuses a call without an access token")
    void refusesWithoutToken(String token) {
        assertThat(useCase.execute(LESSON_ID, 10, token)).isEqualTo(Outcome.INVALID);

        verify(virtualApiClient, never()).saveLessonProgress(anyString(), anyInt(), anyString());
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("upstreamFailures")
    @DisplayName("maps each upstream failure to its outcome, never throwing")
    void mapsUpstreamFailures(RuntimeException failure, Outcome expected) {
        when(virtualApiClient.saveLessonProgress(LESSON_ID, 10, TOKEN)).thenThrow(failure);

        assertThat(useCase.execute(LESSON_ID, 10, TOKEN)).isEqualTo(expected);
    }

    private static Stream<Arguments> upstreamFailures() {
        return Stream.of(
                Arguments.of(new VirtualApiClient.NotFoundException("Lesson progress not found: 404"),
                        Outcome.NOT_FOUND),
                Arguments.of(new VirtualApiClient.ForbiddenException("Forbidden: 403"), Outcome.FORBIDDEN),
                Arguments.of(new VirtualApiClient.RejectedException("Lesson progress rejected: 400", 400),
                        Outcome.REJECTED),
                Arguments.of(new VirtualApiClient.ServiceUnavailableException("Virtual API unavailable"),
                        Outcome.UNAVAILABLE),
                Arguments.of(new IllegalStateException("unexpected"), Outcome.UNAVAILABLE));
    }
}
