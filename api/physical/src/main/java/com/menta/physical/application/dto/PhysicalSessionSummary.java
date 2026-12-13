package com.menta.physical.application.dto;

/**
 * Cross-module read shape that says which class a session id is: its course and when it starts, whatever the
 * session's or the course's status (#924). Plain types only; no availability, which this shape does not need.
 *
 * @param sessionId canonical id of the session
 * @param courseId canonical id of its course
 * @param courseTitle title of the course
 * @param scheduledAt start of the session, ISO-8601 in UTC
 */
public record PhysicalSessionSummary(String sessionId, String courseId, String courseTitle, String scheduledAt) {
}
