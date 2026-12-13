package com.menta.app.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.menta.billing.application.dto.PhysicalSessionInfo;
import com.menta.physical.application.dto.PhysicalSessionSummary;
import com.menta.physical.application.port.in.PhysicalCourseAvailabilityPort;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The adapter bridges Billing's port to Physical's entry port in one call and parses the UTC start. */
class PhysicalSessionLookupAdapterTest {

    private final PhysicalCourseAvailabilityPort physicalPort = mock(PhysicalCourseAvailabilityPort.class);
    private final PhysicalSessionLookupAdapter adapter = new PhysicalSessionLookupAdapter(physicalPort);

    @Test
    void maps_every_session_with_one_call_to_physical() {
        List<String> ids = List.of("s-1", "s-2");
        when(physicalPort.findSessionsByIds(ids)).thenReturn(Map.of(
            "s-1", new PhysicalSessionSummary("s-1", "c-1", "Salsa", "2026-11-20T22:00:00Z")));

        assertThat(adapter.findSessions(ids)).containsOnly(
            Map.entry("s-1", new PhysicalSessionInfo("s-1", "c-1", "Salsa", Instant.parse("2026-11-20T22:00:00Z"))));
        verify(physicalPort).findSessionsByIds(ids);
        verifyNoMoreInteractions(physicalPort);
    }
}
