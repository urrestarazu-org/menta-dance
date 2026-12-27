package com.menta.billing.application.dto;

import java.time.Instant;

/**
 * Which class a physical session id is (#924): its course, the course title and when it starts.
 *
 * @param sessionId id of the session
 * @param courseId id of its course
 * @param courseTitle title of the course
 * @param scheduledAt start of the session, in UTC
 */
public record PhysicalSessionInfo(String sessionId, String courseId, String courseTitle, Instant scheduledAt) {
}
