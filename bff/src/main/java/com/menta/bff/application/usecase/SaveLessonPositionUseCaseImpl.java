package com.menta.bff.application.usecase;

import com.menta.bff.application.port.out.VirtualApiClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of {@link SaveLessonPositionUseCase} (#364). The player calls it every few seconds, so an expected
 * refusal is logged at debug level only; neither the token nor an upstream body ever reaches a log.
 */
@Slf4j
@RequiredArgsConstructor
public class SaveLessonPositionUseCaseImpl implements SaveLessonPositionUseCase {

    private final VirtualApiClient virtualApiClient;

    @Override
    public Outcome execute(String lessonId, Integer positionSeconds, String accessToken) {
        String id = UuidFormat.normalize(lessonId);
        if (id == null || accessToken == null || accessToken.isBlank() || !inRange(positionSeconds)) {
            return Outcome.INVALID;
        }
        try {
            virtualApiClient.saveLessonProgress(id, positionSeconds, accessToken);
            return Outcome.SAVED;
        } catch (VirtualApiClient.NotFoundException e) {
            return refused(Outcome.NOT_FOUND, e);
        } catch (VirtualApiClient.ForbiddenException e) {
            return refused(Outcome.FORBIDDEN, e);
        } catch (VirtualApiClient.RejectedException e) {
            return refused(Outcome.REJECTED, e);
        } catch (RuntimeException e) {
            log.warn("Lesson position not saved, Virtual API unavailable: {}", e.getClass().getSimpleName());
            return Outcome.UNAVAILABLE;
        }
    }

    private static boolean inRange(Integer positionSeconds) {
        return positionSeconds != null && positionSeconds >= 0 && positionSeconds <= MAX_POSITION_SECONDS;
    }

    private static Outcome refused(Outcome outcome, RuntimeException e) {
        // The adapter's messages carry the status at most.
        log.debug("Lesson position not saved ({}): {}", outcome, e.getMessage());
        return outcome;
    }
}
