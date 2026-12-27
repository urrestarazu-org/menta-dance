package com.menta.app.billing;

import com.menta.billing.application.dto.PhysicalSessionInfo;
import com.menta.billing.application.port.out.PhysicalSessionLookupPort;
import com.menta.physical.application.dto.PhysicalSessionSummary;
import com.menta.physical.application.port.in.PhysicalCourseAvailabilityPort;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Implements Billing's {@link PhysicalSessionLookupPort} by calling Physical's entry port directly (#924): a plain
 * Java call inside {@code api:app}, never HTTP or a shared schema (ADR-0037), the same composition as {@link
 * PhysicalCourseAvailabilityAdapter}. The whole purchase is resolved with one call, so the cost does not grow with
 * the number of classes.
 */
@Component
@RequiredArgsConstructor
public class PhysicalSessionLookupAdapter implements PhysicalSessionLookupPort {

    private final PhysicalCourseAvailabilityPort physicalCourseAvailabilityPort;

    @Override
    public Map<String, PhysicalSessionInfo> findSessions(Collection<String> sessionIds) {
        Map<String, PhysicalSessionInfo> result = new LinkedHashMap<>();
        physicalCourseAvailabilityPort.findSessionsByIds(sessionIds).forEach((id, session) ->
            result.put(id, toInfo(session)));
        return Map.copyOf(result);
    }

    private static PhysicalSessionInfo toInfo(PhysicalSessionSummary session) {
        return new PhysicalSessionInfo(
            session.sessionId(), session.courseId(), session.courseTitle(), Instant.parse(session.scheduledAt())
        );
    }
}
