"use strict";

/**
 * Extracts the session id from the text a door reader scanned.
 *
 * The program only extracts; it never verifies the signature, the expiry or
 * any other claim of the QR: the API does that (ADR-0050, decision 2).
 *
 * Provisional format (api/physical `QrCredentialParser`):
 *   qr:<studentId>:<sessionId>:<jti>:<exp>
 *
 * The API route variable is a UUID (`SessionId.of` / OpenAPI `format: uuid`),
 * so anything else is rejected here. That guarantees a hostile QR can never
 * alter the request path (`../`, `?`, `#`, encoded slashes, ...).
 */

const PREFIX = "qr";
const SEGMENT_COUNT = 5;
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Whitespace or control characters never belong to a QR credential (the API would reject it). */
const FORBIDDEN_CHARS = /[\s\u0000-\u001f\u007f]/;

/** Same cap as the API for `qrCredentials` (CheckInRequest): above it the API answers 400. */
const QR_MAX_LENGTH = 512;

/**
 * @param {unknown} text the scanned text, exactly as the reader delivered it
 * @returns {string|null} the session id, or null when the text has an unexpected shape
 */
function extractSessionId(text) {
  if (typeof text !== "string" || text.length === 0 || text.length > QR_MAX_LENGTH) {
    return null;
  }
  if (FORBIDDEN_CHARS.test(text)) {
    return null;
  }
  const segments = text.split(":");
  if (segments.length !== SEGMENT_COUNT || segments[0] !== PREFIX) {
    return null;
  }
  if (segments.some((segment) => segment.length === 0)) {
    return null;
  }
  const sessionId = segments[2];
  return UUID_PATTERN.test(sessionId) ? sessionId : null;
}

module.exports = { extractSessionId, QR_MAX_LENGTH };
