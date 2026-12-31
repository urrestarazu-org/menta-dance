package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.AssignedSession;
import com.menta.bff.application.port.out.PhysicalSessionsApiClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of {@link GetUpcomingClassesUseCase}.
 *
 * <p>The backend works in UTC and needs the range (ADR-0048): the section asks {@code sessions/me} for the
 * half-open range {@code [now, now + 31 days)}, where "now" is the instant of the injected {@link Clock}. The 31 days
 * fit well inside the 92 days the API accepts and cover the next monthly cycle of a class. Holds, pending payments
 * and cancelled sessions are excluded upstream; this class only sorts by start and words the instants in the
 * academy's zone.
 * </p>
 *
 * <p>Fails closed without propagating and without hiding the failure: a request without a token makes no call, and
 * an unavailable API flags the section so the page shows a notice instead of "no classes". Log lines carry the
 * exception class only, so neither the token nor an upstream body can reach them.
 * </p>
 */
@Slf4j
@RequiredArgsConstructor
public class GetUpcomingClassesUseCaseImpl implements GetUpcomingClassesUseCase {

    /** How far ahead the section looks, from the current instant. */
    static final Duration LOOK_AHEAD = Duration.ofDays(31);

    private static final String DEFAULT_COURSE_NAME = "Clase";

    private final PhysicalSessionsApiClient physicalSessionsApiClient;
    private final Clock clock;
    private final ZoneId displayZone;

    @Override
    public UpcomingClassesView execute(String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            return new UpcomingClassesView(List.of(), true);
        }
        Instant now = clock.instant();
        try {
            List<UpcomingClassesView.Row> rows = physicalSessionsApiClient
                    .findMySessions(accessToken, now, now.plus(LOOK_AHEAD))
                    .stream()
                    .sorted(Comparator.comparing(AssignedSession::scheduledAt))
                    .map(this::toRow)
                    .toList();
            return new UpcomingClassesView(rows, false);
        } catch (PhysicalSessionsApiClient.ServiceUnavailableException e) {
            log.warn("Upcoming classes unavailable, rendering the section with a notice: {}",
                    e.getClass().getSimpleName());
            return new UpcomingClassesView(List.of(), true);
        }
    }

    private UpcomingClassesView.Row toRow(AssignedSession session) {
        String name = session.courseName();
        return new UpcomingClassesView.Row(
                ClassLabels.day(session.scheduledAt(), displayZone),
                ClassLabels.time(session.scheduledAt(), displayZone),
                name == null || name.isBlank() ? DEFAULT_COURSE_NAME : name);
    }
}
