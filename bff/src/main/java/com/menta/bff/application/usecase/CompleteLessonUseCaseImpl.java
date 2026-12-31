package com.menta.bff.application.usecase;

import com.menta.bff.application.port.out.VirtualApiClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of {@link CompleteLessonUseCase} (#364). Every upstream failure reads the same to the student (an
 * error notice and a retry); the log names the failure's class only, never the token or an upstream body.
 */
@Slf4j
@RequiredArgsConstructor
public class CompleteLessonUseCaseImpl implements CompleteLessonUseCase {

    private final VirtualApiClient virtualApiClient;

    @Override
    public Outcome execute(String lessonId, String accessToken) {
        String id = UuidFormat.normalize(lessonId);
        if (id == null) {
            return Outcome.INVALID;
        }
        if (accessToken == null || accessToken.isBlank()) {
            return Outcome.FAILED;
        }
        try {
            virtualApiClient.completeLesson(id, accessToken);
            return Outcome.COMPLETED;
        } catch (RuntimeException e) {
            log.warn("Lesson not marked as completed: {}", e.getClass().getSimpleName());
            return Outcome.FAILED;
        }
    }
}
