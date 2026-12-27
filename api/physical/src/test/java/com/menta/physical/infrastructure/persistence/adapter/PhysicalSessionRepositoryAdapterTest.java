package com.menta.physical.infrastructure.persistence.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.physical.application.dto.SessionSummaryRow;
import com.menta.physical.domain.model.CourseId;
import com.menta.physical.domain.model.PhysicalSession;
import com.menta.physical.domain.model.SessionId;
import com.menta.physical.infrastructure.persistence.entity.PhysicalSessionJpaEntity;
import com.menta.physical.infrastructure.persistence.repository.PhysicalSessionAvailabilityProjection;
import com.menta.physical.infrastructure.persistence.repository.PhysicalSessionJpaRepository;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PhysicalSessionRepositoryAdapterTest {

    private final PhysicalSessionJpaRepository sessionRepository = mock(PhysicalSessionJpaRepository.class);
    // Fixed far from the wall clock so an adapter that read Instant.now() could not pass by chance.
    private static final Instant NOW = Instant.parse("2030-03-15T12:00:00Z");
    private final PhysicalSessionRepositoryAdapter adapter =
        new PhysicalSessionRepositoryAdapter(sessionRepository, () -> NOW);

    private static byte[] toBytes(UUID uuid) {
        ByteBuffer buffer = ByteBuffer.wrap(new byte[16]);
        buffer.putLong(uuid.getMostSignificantBits());
        buffer.putLong(uuid.getLeastSignificantBits());
        return buffer.array();
    }

    private static PhysicalSessionAvailabilityProjection projection(
        UUID id, UUID courseId, Instant scheduledAt, int capacity, int assignedSpots, String status
    ) {
        PhysicalSessionAvailabilityProjection projection = mock(PhysicalSessionAvailabilityProjection.class);
        when(projection.getId()).thenReturn(toBytes(id));
        when(projection.getCourseId()).thenReturn(toBytes(courseId));
        when(projection.getScheduledAt()).thenReturn(scheduledAt);
        when(projection.getCapacity()).thenReturn(capacity);
        when(projection.getAssignedSpots()).thenReturn(assignedSpots);
        when(projection.getActiveCapacityHolds()).thenReturn(0);
        when(projection.getStatus()).thenReturn(status);
        when(projection.getNotes()).thenReturn(null);
        return projection;
    }

    @Test
    void find_scheduled_maps_every_projection_to_domain() {
        CourseId courseId = CourseId.generate();
        UUID sessionId = UUID.randomUUID();
        Instant from = Instant.now();
        Instant to = from.plusSeconds(86400);
        PhysicalSessionAvailabilityProjection scheduledProjection =
            projection(sessionId, courseId.getValue(), from, 20, 5, "SCHEDULED");
        when(sessionRepository.findScheduledWithAvailability(any(), any(), any(), any()))
            .thenReturn(List.of(scheduledProjection));

        List<PhysicalSession> result = adapter.findScheduled(courseId, from, to);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getId().getValue()).isEqualTo(sessionId);
    }

    @Test
    void find_managed_maps_every_projection_regardless_of_status() {
        CourseId courseId = CourseId.generate();
        UUID sessionId = UUID.randomUUID();
        Instant from = Instant.now();
        Instant to = from.plusSeconds(86400);
        PhysicalSessionAvailabilityProjection cancelledProjection =
            projection(sessionId, courseId.getValue(), from, 20, 5, "CANCELLED");
        when(sessionRepository.findManagedWithAvailability(any(), any(), any(), any()))
            .thenReturn(List.of(cancelledProjection));

        List<PhysicalSession> result = adapter.findManaged(courseId, from, to);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getStatus().name()).isEqualTo("CANCELLED");
    }

    @Test
    void find_by_id_returns_empty_when_absent() {
        SessionId id = SessionId.generate();
        when(sessionRepository.findByIdWithAvailability(any(), any())).thenReturn(Optional.empty());

        assertThat(adapter.findById(id)).isEmpty();
    }

    @Test
    void save_persists_then_re_reads_through_the_availability_query() {
        CourseId courseId = CourseId.generate();
        PhysicalSession session = PhysicalSession.create(courseId, Instant.now().plusSeconds(3600), 20, "Nota");
        when(sessionRepository.save(any(PhysicalSessionJpaEntity.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
        PhysicalSessionAvailabilityProjection reReadProjection = projection(
            session.getId().getValue(), courseId.getValue(), session.getScheduledAt(), 20, 3, "SCHEDULED"
        );
        when(sessionRepository.findByIdWithAvailability(any(), any())).thenReturn(Optional.of(reReadProjection));

        PhysicalSession saved = adapter.save(session);

        // Proves the adapter never trusts the in-memory argument's own
        // assignedSpots (0, since it was just created) -- it re-reads the
        // live-availability query instead, which here reports 3.
        assertThat(saved.getAssignedSpots()).isEqualTo(3);
    }

    @Test
    void save_all_returns_freshly_created_sessions_with_zero_availability() {
        CourseId courseId = CourseId.generate();
        PhysicalSession session = PhysicalSession.create(courseId, Instant.now().plusSeconds(3600), 20, null);
        when(sessionRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));

        List<PhysicalSession> saved = adapter.saveAll(List.of(session));

        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getAssignedSpots()).isZero();
        assertThat(saved.get(0).getAvailableSpots()).isEqualTo(20);
    }

    @Test
    void has_future_assigned_sessions_delegates_to_the_repository() {
        CourseId courseId = CourseId.generate();
        when(sessionRepository.existsFutureAssignedSession(any(), any())).thenReturn(true);

        assertThat(adapter.hasFutureAssignedSessions(courseId)).isTrue();
    }

    @Test
    void find_existing_scheduled_at_delegates_to_the_course_scoped_query() {
        CourseId courseId = CourseId.generate();
        Instant taken = Instant.parse("2026-09-02T20:00:00Z");
        Instant free = Instant.parse("2026-09-09T20:00:00Z");
        when(sessionRepository.findScheduledAtByCourseIdAndScheduledAtIn(courseId.getValue(), List.of(taken, free)))
            .thenReturn(List.of(taken));

        assertThat(adapter.findExistingScheduledAt(courseId, List.of(taken, free))).containsExactly(taken);
    }

    @Test
    void find_existing_scheduled_at_skips_the_query_for_no_candidates() {
        CourseId courseId = CourseId.generate();

        assertThat(adapter.findExistingScheduledAt(courseId, List.of())).isEmpty();
        verifyNoInteractions(sessionRepository);
    }

    @Test
    void find_scheduled_passes_the_clock_now_to_the_availability_query() {
        CourseId courseId = CourseId.generate();
        Instant from = NOW.minusSeconds(60);
        Instant to = NOW.plusSeconds(86400);
        when(sessionRepository.findScheduledWithAvailability(any(), any(), any(), any())).thenReturn(List.of());

        adapter.findScheduled(courseId, from, to);

        verify(sessionRepository).findScheduledWithAvailability(courseId.getValue(), from, to, NOW);
    }

    @Test
    void find_managed_passes_the_clock_now_to_the_availability_query() {
        CourseId courseId = CourseId.generate();
        Instant from = NOW.minusSeconds(60);
        Instant to = NOW.plusSeconds(86400);
        when(sessionRepository.findManagedWithAvailability(any(), any(), any(), any())).thenReturn(List.of());

        adapter.findManaged(courseId, from, to);

        verify(sessionRepository).findManagedWithAvailability(courseId.getValue(), from, to, NOW);
    }

    @Test
    void find_managed_across_courses_passes_the_clock_now_to_the_availability_query() {
        Instant from = NOW.minusSeconds(60);
        Instant to = NOW.plusSeconds(86400);
        when(sessionRepository.findManagedAcrossCoursesWithAvailability(any(), any(), any())).thenReturn(List.of());

        adapter.findManagedAcrossCourses(from, to);

        verify(sessionRepository).findManagedAcrossCoursesWithAvailability(from, to, NOW);
    }

    @Test
    void find_by_id_passes_the_clock_now_to_the_availability_query() {
        SessionId id = SessionId.generate();
        when(sessionRepository.findByIdWithAvailability(any(), any())).thenReturn(Optional.empty());

        adapter.findById(id);

        verify(sessionRepository).findByIdWithAvailability(id.getValue(), NOW);
    }

    @Test
    void has_future_assigned_sessions_passes_the_clock_now_to_the_repository() {
        CourseId courseId = CourseId.generate();
        when(sessionRepository.existsFutureAssignedSession(any(), any())).thenReturn(false);

        adapter.hasFutureAssignedSessions(courseId);

        verify(sessionRepository).existsFutureAssignedSession(courseId.getValue(), NOW);
    }

    @Test
    void find_summaries_by_ids_reads_the_raw_ids_in_one_query() {
        UUID id = UUID.randomUUID();
        SessionSummaryRow row = new SessionSummaryRow(
            id, UUID.randomUUID(), "Salsa", Instant.parse("2026-11-20T22:00:00Z"));
        when(sessionRepository.findSummariesByIds(List.of(id))).thenReturn(List.of(row));

        assertThat(adapter.findSummariesByIds(List.of(
            SessionId.of(id)))).containsExactly(row);
    }

    @Test
    void find_summaries_by_ids_of_nothing_does_not_query() {
        assertThat(adapter.findSummariesByIds(List.of())).isEmpty();

        verifyNoInteractions(sessionRepository);
    }
}
