"use strict";
const crypto = require("node:crypto");
const { extractSessionId } = require("./qr");
const { toOutcome, invalidFormatOutcome, locallyRateLimitedOutcome } = require("./outcome");

/**
 * Core of the bridge: one scanned text in, one door notification out.
 *
 *   scan -> extract sessionId -> check-in client -> outcome -> notifier + log
 *
 * Decisions (ADR-0050):
 * - The QR text is forwarded as read; only the sessionId is extracted.
 * - A QR with an unexpected shape never reaches the API.
 * - Duplicate reads: a GM65 may deliver the same code twice in a row. An
 *   identical text seen again within `duplicateWindowMs` of its first read (or
 *   while its call is still in flight) is ignored: no second API call and no
 *   second notification. The window is fixed from the first read, not
 *   sliding, so a student who deliberately shows the code again after it
 *   (e.g. after a rejection) is answered again once the window passes.
 * - `Retry-After` (429 and 503): until it elapses, scans are answered locally
 *   without calling the API.
 * - Logs carry the sessionId and a short non-reversible fingerprint of the QR
 *   (first 8 hex chars of its SHA-256) for correlation; never the QR text or
 *   the device token.
 */

const LEVEL_BY_CATEGORY = { accepted: "info", rejected: "warn", offline: "error" };

const sha256 = (text) => crypto.createHash("sha256").update(text).digest("hex");

/**
 * @param {object} options
 * @param {{checkIn: Function}} options.client
 * @param {{notify: Function}} options.notifier
 * @param {{info: Function, warn: Function, error: Function}} options.logger
 * @param {() => number} [options.now] epoch milliseconds
 * @param {number} [options.duplicateWindowMs]
 */
function createBridge({ client, notifier, logger, now = Date.now, duplicateWindowMs = 2000 }) {
  const firstSeenAt = new Map(); // fingerprint -> epoch ms of the first read
  const inFlight = new Set();
  let blockedUntil = 0;

  function isDuplicate(fingerprint, at) {
    for (const [key, seen] of firstSeenAt) {
      if (at - seen >= duplicateWindowMs) firstSeenAt.delete(key);
    }
    return inFlight.has(fingerprint) || firstSeenAt.has(fingerprint);
  }

  async function resolveOutcome(sessionId, text) {
    if (sessionId === null) return { outcome: invalidFormatOutcome(), result: null };
    if (now() < blockedUntil) return { outcome: locallyRateLimitedOutcome(), result: null };
    try {
      const result = await client.checkIn({ sessionId, qrCredentials: text });
      const outcome = toOutcome(result);
      if (outcome.retryAfterMs) blockedUntil = now() + outcome.retryAfterMs;
      return { outcome, result };
    } catch (e) {
      logger.error("client_failed", { error: e && e.name });
      return { outcome: toOutcome(null), result: null };
    }
  }

  /**
   * @param {{index?: number, content?: unknown}} scan payload of the reader's `scan` event
   * @returns {Promise<object|null>} the outcome, or null when the scan was ignored as a duplicate
   */
  async function handleScan(scan) {
    const text = scan && typeof scan.content === "string" ? scan.content : null;
    const index = scan ? scan.index : undefined;
    const fingerprint = text === null ? null : sha256(text);
    const short = fingerprint === null ? undefined : fingerprint.slice(0, 8);

    if (fingerprint !== null) {
      if (isDuplicate(fingerprint, now())) {
        logger.info("duplicate_ignored", { index, qr: short });
        return null;
      }
      firstSeenAt.set(fingerprint, now());
      inFlight.add(fingerprint);
    }

    try {
      const sessionId = text === null ? null : extractSessionId(text);
      const { outcome, result } = await resolveOutcome(sessionId, text);

      logger[LEVEL_BY_CATEGORY[outcome.category] || "warn"]("check_in", {
        index,
        session: sessionId === null ? undefined : sessionId,
        qr: short,
        category: outcome.category,
        code: outcome.code,
        attempts: result ? result.attempts : undefined,
      });
      await notify(outcome);
      return outcome;
    } finally {
      if (fingerprint !== null) inFlight.delete(fingerprint);
    }
  }

  async function notify(outcome) {
    try {
      await notifier.notify(outcome);
    } catch (e) {
      logger.error("notifier_failed", { error: e && e.name });
    }
  }

  return { handleScan };
}

module.exports = { createBridge };
