package com.menta.physical.infrastructure.persistence.repository;

import com.menta.physical.application.dto.SessionSummaryRow;
import com.menta.physical.infrastructure.persistence.entity.PhysicalSessionJpaEntity;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data repository over the {@code physical_sessions} table.
 *
 * <p>Besides plain CRUD it exposes native queries that compute availability live, and the locking
 * capacity read used by the capacity-assignment claim path. Used only through the persistence
 * adapters; it never leaves the infrastructure layer.
 */
public interface PhysicalSessionJpaRepository extends JpaRepository<PhysicalSessionJpaEntity, UUID> {

    /**
     * {@code assignedSpots}/{@code activeCapacityHolds} are correlated
     * subqueries evaluated at query time — a live COUNT against committed
     * rows, never a cached counter (see {@code PhysicalSession}'s Javadoc).
     * A hold counts only while {@code expires_at > :now}. Public-safe: only
     * {@code SCHEDULED} sessions (US-PHYSICAL-006) — a cancelled session
     * must never be offered as available to an external visitor.
     *
     * <p>The range is half-open {@code [from, to)}: a session exactly at
     * {@code from} is returned, one exactly at {@code to} is not. Results are
     * ordered by {@code scheduled_at} ascending. The management read
     * {@link #findManagedWithAvailability} deliberately stays inclusive at
     * both ends.</p>
     */
    @Query(
        value = "SELECT s.id AS id, s.course_id AS courseId, s.scheduled_at AS scheduledAt, "
            + "s.capacity AS capacity, "
            + "(SELECT COUNT(*) FROM physical_capacity_assignments a WHERE a.session_id = s.id) "
            + "AS assignedSpots, "
            + "(SELECT COUNT(*) FROM physical_capacity_holds h "
            + "WHERE h.session_id = s.id AND h.converted_at IS NULL AND h.expires_at > :now) "
            + "AS activeCapacityHolds, "
            + "s.status AS status, s.notes AS notes "
            + "FROM physical_sessions s "
            + "WHERE s.course_id = :courseId AND s.scheduled_at >= :from AND s.scheduled_at < :to "
            + "AND s.status = 'SCHEDULED' "
            + "ORDER BY s.scheduled_at ASC",
        nativeQuery = true
    )
    List<PhysicalSessionAvailabilityProjection> findScheduledWithAvailability(
        @Param("courseId") UUID courseId,
        @Param("from") Instant from,
        @Param("to") Instant to,
        @Param("now") Instant now
    );

    /**
     * Management read (US-PHYSICAL-006 escenario 3): every status, unlike
     * {@link #findScheduledWithAvailability} above. The range stays inclusive
     * at both ends ({@code BETWEEN}), unlike that half-open public read.
     */
    @Query(
        value = "SELECT s.id AS id, s.course_id AS courseId, s.scheduled_at AS scheduledAt, "
            + "s.capacity AS capacity, "
            + "(SELECT COUNT(*) FROM physical_capacity_assignments a WHERE a.session_id = s.id) "
            + "AS assignedSpots, "
            + "(SELECT COUNT(*) FROM physical_capacity_holds h "
            + "WHERE h.session_id = s.id AND h.converted_at IS NULL AND h.expires_at > :now) "
            + "AS activeCapacityHolds, "
            + "s.status AS status, s.notes AS notes "
            + "FROM physical_sessions s "
            + "WHERE s.course_id = :courseId AND s.scheduled_at BETWEEN :from AND :to "
            + "ORDER BY s.scheduled_at ASC",
        nativeQuery = true
    )
    List<PhysicalSessionAvailabilityProjection> findManagedWithAvailability(
        @Param("courseId") UUID courseId,
        @Param("from") Instant from,
        @Param("to") Instant to,
        @Param("now") Instant now
    );

    /**
     * Cross-course management read for the staff range listing (#355): every status and every course
     * status, in the half-open range {@code [from, to)}, joined with the course in the same
     * statement so no course is read per session.
     *
     * <p>The {@code assignedSpots}/{@code activeCapacityHolds} subqueries are the same ones every
     * availability read uses (live counts, a hold counting only while unconverted and {@code
     * expires_at > :now}), so the occupied figure cannot drift from the availability arithmetic.
     * Ordering is total: start time, then course title, then session id.</p>
     */
    @Query(
        value = "SELECT s.id AS id, s.course_id AS courseId, s.scheduled_at AS scheduledAt, "
            + "s.capacity AS capacity, "
            + "(SELECT COUNT(*) FROM physical_capacity_assignments a WHERE a.session_id = s.id) "
            + "AS assignedSpots, "
            + "(SELECT COUNT(*) FROM physical_capacity_holds h "
            + "WHERE h.session_id = s.id AND h.converted_at IS NULL AND h.expires_at > :now) "
            + "AS activeCapacityHolds, "
            + "s.status AS status, s.notes AS notes, "
            + "c.title AS courseTitle, c.duration_minutes AS courseDurationMinutes "
            + "FROM physical_sessions s "
            + "JOIN physical_courses c ON c.id = s.course_id "
            + "WHERE s.scheduled_at >= :from AND s.scheduled_at < :to "
            + "ORDER BY s.scheduled_at ASC, c.title ASC, s.id ASC",
        nativeQuery = true
    )
    List<PhysicalSessionWithCourseProjection> findManagedAcrossCoursesWithAvailability(
        @Param("from") Instant from,
        @Param("to") Instant to,
        @Param("now") Instant now
    );

    /** Single-session read with the same live availability computation, for update flows. */
    @Query(
        value = "SELECT s.id AS id, s.course_id AS courseId, s.scheduled_at AS scheduledAt, "
            + "s.capacity AS capacity, "
            + "(SELECT COUNT(*) FROM physical_capacity_assignments a WHERE a.session_id = s.id) "
            + "AS assignedSpots, "
            + "(SELECT COUNT(*) FROM physical_capacity_holds h "
            + "WHERE h.session_id = s.id AND h.converted_at IS NULL AND h.expires_at > :now) "
            + "AS activeCapacityHolds, "
            + "s.status AS status, s.notes AS notes "
            + "FROM physical_sessions s "
            + "WHERE s.id = :sessionId",
        nativeQuery = true
    )
    Optional<PhysicalSessionAvailabilityProjection> findByIdWithAvailability(
        @Param("sessionId") UUID sessionId, @Param("now") Instant now
    );

    /**
     * Step 1 of the capacity-assignment claim (issue #216): take the
     * exclusive row lock on {@code physical_sessions} AND read the capacity
     * in a single locking statement.
     *
     * <p><b>Why this is not a projection read.</b> The previous shape of
     * this method reused {@link #findByIdWithAvailability}'s correlated
     * {@code COUNT(*)} subqueries under a {@code FOR UPDATE} clause. Those
     * subqueries are non-locking consistent reads: {@code FOR UPDATE} on
     * the outer {@code physical_sessions} row does not extend to them, so
     * {@code assignedSpots} was decided from the transaction's MVCC
     * snapshot — which, under REPEATABLE READ, can predate a peer's commit
     * and let two claims both see {@code assignedSpots = 0 < capacity = 1}.
     * Measured on MySQL 8.0 with two raw connections: overselling 2/1.</p>
     *
     * <p>A locking read always reads the latest committed row version, so
     * this statement carries no snapshot hazard. It is deliberately the
     * ONLY thing this query does: the assigned count comes from
     * {@link PhysicalCapacityAssignmentJpaRepository#countBySessionIdForUpdate},
     * a second locking read. Both statements locking is what makes the
     * claim path immune; see that method's Javadoc.</p>
     *
     * @return the session's capacity, or empty when the session does not exist
     */
    @Query(
        value = "SELECT s.capacity FROM physical_sessions s WHERE s.id = :sessionId FOR UPDATE",
        nativeQuery = true
    )
    Optional<Integer> lockCapacityForUpdate(@Param("sessionId") UUID sessionId);

    /**
     * US-PHYSICAL-005 escenario 4: guards course deactivation.
     *
     * <p>JPQL on purpose, not a native {@code SELECT EXISTS(...)}: MySQL returns that expression as
     * {@code BIGINT}, which Connector/J maps to {@code Long}, and Spring Data then fails with
     * {@code ClassCastException} coercing it to {@code boolean} (#748). An in-memory database
     * returns a {@code Boolean} and hides the problem, so this is covered against real MySQL in
     * {@code PhysicalCourseManagementIntegrationTest}.</p>
     */
    @Query(
        "SELECT COUNT(a) > 0 FROM PhysicalCapacityAssignmentJpaEntity a, PhysicalSessionJpaEntity s "
            + "WHERE a.sessionId = s.id AND s.courseId = :courseId AND s.scheduledAt > :now"
    )
    boolean existsFutureAssignedSession(@Param("courseId") UUID courseId, @Param("now") Instant now);

    /** Instants of the course's sessions, whatever their status, among the given candidates (#743). */
    @Query(
        "SELECT s.scheduledAt FROM PhysicalSessionJpaEntity s "
            + "WHERE s.courseId = :courseId AND s.scheduledAt IN :candidates ORDER BY s.scheduledAt ASC"
    )
    List<Instant> findScheduledAtByCourseIdAndScheduledAtIn(
        @Param("courseId") UUID courseId, @Param("candidates") Collection<Instant> candidates
    );

    /**
     * The course and the start of each given session, with the course title, in one statement (#924). Whatever
     * the status of the session or of its course; an unknown id is simply not returned.
     */
    @Query(
        "SELECT new com.menta.physical.application.dto.SessionSummaryRow(s.id, s.courseId, c.title, s.scheduledAt) "
            + "FROM PhysicalSessionJpaEntity s, PhysicalCourseJpaEntity c "
            + "WHERE c.id = s.courseId AND s.id IN :sessionIds"
    )
    List<SessionSummaryRow> findSummariesByIds(@Param("sessionIds") Collection<UUID> sessionIds);
}
