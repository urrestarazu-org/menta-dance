package com.menta.bff.application.usecase;

/**
 * One change of the account history, worded for the screen.
 *
 * @param occurredAt    the instant, ISO-8601 UTC, for the machine-readable {@code <time>} attribute
 * @param occurredLabel the moment in the academy's zone, e.g. {@code "13 de diciembre de 2026, 12:00"}
 * @param action        what happened, in Spanish; an action the screen does not know is shown as the API names it
 * @param detail        the change, e.g. {@code "Alumno/a → Profesor/a"} or {@code "Con enlace de activación"}
 * @param actor         email of who made it, or a neutral label when that account no longer exists
 */
public record UserHistoryRow(
        String occurredAt, String occurredLabel, String action, String detail, String actor) {
}
