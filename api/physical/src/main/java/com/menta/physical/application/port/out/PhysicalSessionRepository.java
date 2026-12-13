package com.menta.physical.application.port.out;

import com.menta.physical.application.dto.SessionSummaryRow;
import com.menta.physical.application.dto.SessionWithCourse;
import com.menta.physical.domain.model.CourseId;
import com.menta.physical.domain.model.PhysicalSession;
import com.menta.physical.domain.model.SessionId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Persistence port for {@link PhysicalSession}. Implementations MUST compute
 * {@code assignedSpots}/{@code activeCapacityHolds} via a live query against
 * committed rows at call time — never a cached counter (see {@link
 * PhysicalSession}'s Javadoc).
 */
public interface PhysicalSessionRepository {

    /**
     * Public-safe read: only {@code SCHEDULED} sessions (US-PHYSICAL-006).
     * A {@code CANCELLED} session must never be shown as available to an
     * external visitor — consumed by {@code PhysicalCourseAvailabilityPort}
     * (#40) and the composed public catalog (#95).
     */
    List<PhysicalSession> findScheduled(CourseId courseId, Instant from, Instant to);

    /**
     * Management read: every session in the range regardless of status —
     * an administrator/professor needs to see cancelled sessions too
     * (US-PHYSICAL-006 escenario 3).
     */
    List<PhysicalSession> findManaged(CourseId courseId, Instant from, Instant to);

    /**
     * Management read across every course: each session starting in the half-open range {@code
     * [from, to)}, whatever its status or its course's status, with the live availability counts and
     * the course data staff listings need, resolved in one query.
     *
     * <p>Ordered by start time, then course title, then session id, so the order is total.
     */
    List<SessionWithCourse> findManagedAcrossCourses(Instant from, Instant to);

    /** Finds a session by id, whatever its status, with live availability counts. */
    Optional<PhysicalSession> findById(SessionId sessionId);

    /** Creates a new session or updates an existing one (matched by {@link PhysicalSession#getId()}). */
    PhysicalSession save(PhysicalSession session);

    /**
     * Persists a batch of brand-new sessions in one transaction.
     *
     * <p>Meant for batch creation only: the returned sessions report zero assigned spots and zero
     * active holds without re-reading each row, so it must not be used for sessions that may
     * already carry assignments.
     */
    List<PhysicalSession> saveAll(List<PhysicalSession> sessions);

    /**
     * Finds which of the given instants already have a session of the course, whatever the status of
     * that session: a {@code CANCELLED} session still counts as existing (#743).
     *
     * <p>Compares the exact UTC instant. Returns the matching instants sorted ascending, each at
     * most once for a course; an empty candidate collection yields an empty list.
     */
    List<Instant> findExistingScheduledAt(CourseId courseId, Collection<Instant> candidates);

    /**
     * US-PHYSICAL-005 escenario 4: a course may not be deactivated while it
     * still has a future session with at least one confirmed assignment —
     * deactivating would silently strand those students.
     */
    boolean hasFutureAssignedSessions(CourseId courseId);

    /**
     * Reads the course and the start of each given session, with the course title, in one query (#924).
     *
     * <p>Whatever the status of the session or of its course. An unknown id is simply absent; an empty
     * collection yields an empty list without a query.
     */
    List<SessionSummaryRow> findSummariesByIds(Collection<SessionId> sessionIds);
}
