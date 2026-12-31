package com.menta.bff.application.usecase;

import java.util.List;

/**
 * View model of the "Próximas clases" section of the "Mis clases" page (#366), already in Spanish.
 *
 * @param rows        upcoming classes with a confirmed spot, soonest first (empty when unavailable)
 * @param unavailable whether the classes could not be read right now
 */
public record UpcomingClassesView(List<Row> rows, boolean unavailable) {

    /** Defensive copy, so the view cannot change after it is built. */
    public UpcomingClassesView {
        rows = List.copyOf(rows);
    }

    /** Whether the API answered but the student has no upcoming class. */
    public boolean empty() {
        return !unavailable && rows.isEmpty();
    }

    /**
     * One upcoming class.
     *
     * @param dateLabel  day in the academy's zone, e.g. "lunes 12 de octubre"
     * @param timeLabel  start time in the academy's zone, {@code HH:mm}
     * @param courseName name of the class, or a neutral label
     */
    public record Row(String dateLabel, String timeLabel, String courseName) {
    }
}
