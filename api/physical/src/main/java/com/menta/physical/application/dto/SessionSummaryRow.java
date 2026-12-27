package com.menta.physical.application.dto;

import java.time.Instant;
import java.util.UUID;

/** A session with the title of its course, as {@code PhysicalSessionRepository#findSummariesByIds} reads it. */
public record SessionSummaryRow(UUID sessionId, UUID courseId, String courseTitle, Instant scheduledAt) {
}
