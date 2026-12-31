package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.AttendanceCheckInKind;
import com.menta.bff.application.dto.AttendanceHistory;
import com.menta.bff.application.dto.AttendanceRecord;
import com.menta.bff.application.port.out.PhysicalAttendanceApiClient;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of {@link GetAttendanceHistoryUseCase}.
 *
 * <p>Every backend date is UTC (ADR-0048), so the month is turned into a range here. The current month is the
 * one the instant of the injected {@link Clock} falls in, in the academy's zone. The selector offers that month and
 * the eleven before it; a requested month outside them (unreadable, future or older) falls back to the current one,
 * never to an error. The range is {@code [first local midnight of the month, first local midnight of the next
 * month)} converted to UTC instants: in Buenos Aires November 2026 is {@code [2026-11-01T03:00:00Z,
 * 2026-12-01T03:00:00Z)}. Each end takes the zone offset of its own date, so in a zone with daylight saving time
 * the range is an hour shorter or longer than the calendar days, and a midnight that does not exist moves to the
 * first valid local time ({@link java.time.LocalDate#atStartOfDay(ZoneId)}). A month is at most 31 days, well
 * inside the 92 days the API accepts.
 * </p>
 *
 * <p>Fails closed without propagating and without hiding the failure: a request without a token makes no call, and
 * an unavailable API flags the section so the page shows a notice instead of "no attendance". Log lines carry the
 * exception class only, so neither the token nor an upstream body can reach them.
 * </p>
 */
@Slf4j
@RequiredArgsConstructor
public class GetAttendanceHistoryUseCaseImpl implements GetAttendanceHistoryUseCase {

    /** How many months the selector offers, the current one included. */
    static final int OFFERED_MONTHS = 12;

    private static final String DEFAULT_COURSE_NAME = "Clase";
    private static final Locale AR = Locale.forLanguageTag("es-AR");
    private static final DateTimeFormatter MONTH_LABEL = DateTimeFormatter.ofPattern("MMMM 'de' uuuu", AR);

    private final PhysicalAttendanceApiClient physicalAttendanceApiClient;
    private final Clock clock;
    private final ZoneId displayZone;

    @Override
    public AttendanceHistoryView execute(String accessToken, String requestedMonth) {
        YearMonth current = YearMonth.from(clock.instant().atZone(displayZone));
        Map<String, String> options = monthOptions(current);
        YearMonth month = resolve(requestedMonth, options, current);
        String monthLabel = MONTH_LABEL.format(month);
        if (accessToken == null || accessToken.isBlank()) {
            return unavailable(month, monthLabel, options);
        }
        Instant from = month.atDay(1).atStartOfDay(displayZone).toInstant();
        Instant to = month.plusMonths(1).atDay(1).atStartOfDay(displayZone).toInstant();
        try {
            AttendanceHistory history = physicalAttendanceApiClient.findMyAttendance(accessToken, from, to);
            List<AttendanceHistoryView.Row> rows = history.records().stream()
                    .sorted(Comparator.comparing(AttendanceRecord::scheduledAt))
                    .map(this::toRow)
                    .toList();
            String attendedLabel = rows.isEmpty() ? null : attendedLabel(history.attended(), monthLabel);
            return new AttendanceHistoryView(month.toString(), monthLabel, options, rows, attendedLabel, false);
        } catch (PhysicalAttendanceApiClient.ServiceUnavailableException e) {
            log.warn("Attendance history unavailable, rendering the section with a notice: {}",
                    e.getClass().getSimpleName());
            return unavailable(month, monthLabel, options);
        }
    }

    private static AttendanceHistoryView unavailable(YearMonth month, String monthLabel, Map<String, String> options) {
        return new AttendanceHistoryView(month.toString(), monthLabel, options, List.of(), null, true);
    }

    /** The current month and the ones before it, newest first, each labelled with a capital initial. */
    private static Map<String, String> monthOptions(YearMonth current) {
        Map<String, String> options = new LinkedHashMap<>();
        for (int i = 0; i < OFFERED_MONTHS; i++) {
            YearMonth month = current.minusMonths(i);
            String label = MONTH_LABEL.format(month);
            options.put(month.toString(), label.substring(0, 1).toUpperCase(AR) + label.substring(1));
        }
        return options;
    }

    /**
     * The requested month when the selector offers it, otherwise the current month. Only an exact offered key is
     * accepted, so anything unreadable, padded, future or too old never reaches the parser.
     */
    private static YearMonth resolve(String requestedMonth, Map<String, String> options, YearMonth current) {
        if (requestedMonth == null || !options.containsKey(requestedMonth)) {
            return current;
        }
        return YearMonth.parse(requestedMonth);
    }

    private AttendanceHistoryView.Row toRow(AttendanceRecord attendance) {
        String name = attendance.courseName();
        return new AttendanceHistoryView.Row(
                ClassLabels.day(attendance.scheduledAt(), displayZone),
                ClassLabels.time(attendance.scheduledAt(), displayZone),
                name == null || name.isBlank() ? DEFAULT_COURSE_NAME : name,
                checkInLabel(attendance.kind()));
    }

    private static String checkInLabel(AttendanceCheckInKind kind) {
        if (kind == null) {
            return "—";
        }
        return switch (kind) {
            case QR -> "QR";
            case MANUAL -> "Manual";
        };
    }

    private static String attendedLabel(int attended, String monthLabel) {
        return "Asististe a " + attended + (attended == 1 ? " clase" : " clases") + " en " + monthLabel + ".";
    }
}
