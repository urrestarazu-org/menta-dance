package com.menta.bff.application.usecase;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** The day label of the account's management pages ({@code 1 de octubre de 2026}), in the academy's zone (#371). */
final class ManagementDates {

    private static final DateTimeFormatter DAY_FORMAT =
            DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-AR"));

    private ManagementDates() {
    }

    static String day(Instant instant, ZoneId zone) {
        return DAY_FORMAT.format(instant.atZone(zone));
    }
}
