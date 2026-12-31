package com.menta.bff.infrastructure.web.dto;

/**
 * JSON body the lesson player sends to save its position (#364): {@code {"positionSeconds": n}}. Boxed so a missing
 * position reads as {@code null} and is refused, instead of silently saving {@code 0} over the stored one. The range
 * is checked by the use case.
 *
 * @param positionSeconds playback position in whole seconds
 */
public record LessonPositionRequest(Integer positionSeconds) {
}
