package com.menta.bff.application.dto;

import java.time.Instant;

/**
 * The caller's progress on one lesson, mirroring {@code LessonProgressResponse} — the shared answer of
 * {@code GET}/{@code PUT /api/v1/virtual/lessons/{lessonId}/progress} and {@code POST .../complete} (#364).
 *
 * @param lessonId        lesson identifier
 * @param positionSeconds saved playback position, in seconds
 * @param completed       whether the student marked the lesson as completed
 * @param completedAt     when it was marked, {@code null} while it is not completed
 */
public record LessonProgress(String lessonId, int positionSeconds, boolean completed, Instant completedAt) {
}
