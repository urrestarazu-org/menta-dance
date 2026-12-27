"use strict";

/**
 * Pure mapping from a check-in client result to what the door has to be told.
 *
 * Three categories only (ADR-0050, decision 7); the future buzzer (PR 3) maps
 * each one to a pattern:
 *   accepted - the entry is registered (201) or was already registered (200)
 *   rejected - the API (or the bridge itself) refused it; the reason is the code
 *   offline  - the API did not answer; nothing is queued
 *
 * Messages are Spanish (UI language of the business); codes are the stable
 * machine-readable `code` of the API problem+json, plus a few local ones.
 */

const CATEGORIES = Object.freeze(new Set(["accepted", "rejected", "offline"]));

// code -> message. Source of the codes: api/physical PhysicalCheckInExceptionHandler.
const REJECTION_MESSAGES = Object.freeze({
  CAPACITY_ASSIGNMENT_REQUIRED: "El alumno no tiene un cupo confirmado para esta clase",
  INVALID_QR_CREDENTIAL: "QR inválido: está mal formado o no corresponde a esta clase",
  EXPIRED_QR_CREDENTIAL: "QR vencido: el alumno tiene que actualizarlo en la app",
  OUTSIDE_CHECK_IN_WINDOW: "Fuera del horario de ingreso de la clase",
  SESSION_CANCELLED: "La clase fue cancelada",
  SESSION_NOT_FOUND: "La clase no existe",
  INVALID_DEVICE_TOKEN: "Credencial del lector inválida: revisá deviceId y deviceToken de la configuración",
  DEVICE_REVOKED: "El lector fue revocado: hay que registrarlo de nuevo",
  DEVICE_EXPIRED: "La credencial del lector venció: hay que registrarlo de nuevo",
  ALREADY_PROCESSING: "El ingreso se está procesando en otro lector: probá de nuevo en unos segundos",
  INVALID_REQUEST: "La API rechazó la solicitud por datos inválidos",
});

const OFFLINE_MESSAGE =
  "Sin conexión con la API: el ingreso NO se registró. Pedí el ingreso a la recepción";

/** Seconds to show for a wait, never below 1. */
function seconds(ms) {
  return Math.max(1, Math.ceil(ms / 1000));
}

function accepted(result) {
  return result.alreadyRegistered || result.status === 200
    ? { category: "accepted", code: "ALREADY_CHECKED_IN", message: "El ingreso ya estaba registrado" }
    : { category: "accepted", code: "CHECKED_IN", message: "Ingreso registrado" };
}

function rejected(result) {
  const code = result.code || `HTTP_${result.status}`;
  const message = REJECTION_MESSAGES[result.code]
    || `Respuesta inesperada de la API (HTTP ${result.status}${result.code ? `, ${result.code}` : ""})`;
  return { category: "rejected", code, message };
}

function rateLimited(result) {
  return {
    category: "rejected",
    code: result.code || "CHECK_IN_RATE_LIMITED",
    message: `Demasiados intentos, esperá ${seconds(result.retryAfterMs)} s antes de volver a escanear`,
    retryAfterMs: result.retryAfterMs,
  };
}

function unavailable(result) {
  return {
    category: "rejected",
    code: result.code || "CHECK_IN_DEGRADED",
    message: `Servicio de check-in no disponible por el momento, reintentá en ${seconds(result.retryAfterMs)} s`,
    retryAfterMs: result.retryAfterMs,
  };
}

/**
 * @param {object} result what `client.checkIn` resolved with
 * @returns {{category: string, code: string, message: string, retryAfterMs?: number}}
 */
function toOutcome(result) {
  switch (result && result.kind) {
    case "accepted": return accepted(result);
    case "rate_limited": return rateLimited(result);
    case "unavailable": return unavailable(result);
    case "rejected": return rejected(result);
    case "offline": return { category: "offline", code: "OFFLINE", message: OFFLINE_MESSAGE };
    default:
      return { category: "rejected", code: "INTERNAL_ERROR", message: "Error interno del puente: resultado desconocido" };
  }
}

/** The scanned text is not a QR credential: nothing is sent to the API. */
function invalidFormatOutcome() {
  return { category: "rejected", code: "INVALID_QR_FORMAT", message: "QR con formato inválido" };
}

/** The bridge is still inside a `Retry-After` window: the scan is answered locally. */
function locallyRateLimitedOutcome() {
  return { category: "rejected", code: "RATE_LIMITED_LOCAL", message: "Demasiados intentos, esperá" };
}

module.exports = {
  toOutcome, invalidFormatOutcome, locallyRateLimitedOutcome, CATEGORIES, REJECTION_MESSAGES,
};
