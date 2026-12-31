package com.menta.bff.application.usecase;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * View model of the "Historial de asistencia" section of the "Mis clases" page (#366), already in Spanish.
 *
 * @param selectedMonth the month shown, as {@code yyyy-MM}
 * @param monthLabel    the month shown in Spanish, e.g. "noviembre de 2026"
 * @param monthOptions  months the selector offers, value ({@code yyyy-MM}) to label, the current one first
 * @param rows          attended sessions of the month, oldest first (empty when unavailable)
 * @param attendedLabel total of attended classes in Spanish, or {@code null} when there is nothing to count
 * @param unavailable   whether the attendance could not be read right now
 */
public record AttendanceHistoryView(
        String selectedMonth, String monthLabel, Map<String, String> monthOptions, List<Row> rows,
        String attendedLabel, boolean unavailable) {

    /** Defensive copies that keep the order of the months, so the view cannot change after it is built. */
    public AttendanceHistoryView {
        monthOptions = Collections.unmodifiableMap(new LinkedHashMap<>(monthOptions));
        rows = List.copyOf(rows);
    }

    /** Whether the API answered but the student attended no class in the month. */
    public boolean empty() {
        return !unavailable && rows.isEmpty();
    }

    /** The Spanish message for a month without attendance. */
    public String emptyMessage() {
        return "No registramos asistencias en " + monthLabel + ".";
    }

    /**
     * One attended session.
     *
     * @param dateLabel    day in the academy's zone, e.g. "lunes 12 de octubre"
     * @param timeLabel    start time in the academy's zone, {@code HH:mm}
     * @param courseName   name of the class, or a neutral label
     * @param checkInLabel how the check-in was made: "QR", "Manual" or "—" when unknown
     */
    public record Row(String dateLabel, String timeLabel, String courseName, String checkInLabel) {
    }
}
