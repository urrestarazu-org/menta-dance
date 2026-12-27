"use strict";
const http = require("node:http");
const https = require("node:https");

/**
 * Check-in client: one JSON POST to the physical check-in endpoint, using only
 * the Node standard library (ADR-0050, decision 3).
 *
 *   POST {apiBaseUrl}/api/v1/physical/sessions/{sessionId}/check-ins
 *   {"type":"QR","qrCredentials":"...","deviceId":"...","deviceToken":"..."}
 *
 * No Authorization header, no cookies, no redirects followed. The client
 * returns typed data and never decides what to play at the door:
 *
 *   { kind: "accepted",     status: 201|200, alreadyRegistered }
 *   { kind: "rate_limited", status: 429, code, retryAfterMs }
 *   { kind: "unavailable",  status: 503, code, retryAfterMs }
 *   { kind: "rejected",     status, code|null }
 *   { kind: "offline",      reason: "timeout"|"network", errorCode }
 *
 * and every result carries `attempts` (2 when a 409 ALREADY_PROCESSING was retried).
 */

const CHECK_IN_PATH = (sessionId) =>
  `/api/v1/physical/sessions/${encodeURIComponent(sessionId)}/check-ins`;

/** Clamp and fallback for `Retry-After` (the API sends 30 s for 503, a window of 60 s for 429). */
const RETRY_AFTER = Object.freeze({ minMs: 1000, maxMs: 300_000, defaultMs: 30_000 });

/** Problem bodies are tiny; anything larger is not read. */
const DEFAULT_MAX_RESPONSE_BYTES = 16 * 1024;

/** Only well-formed machine codes are trusted (they end up in logs). */
const CODE_PATTERN = /^[A-Z][A-Z0-9_]{1,63}$/;

const sleepMs = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

/**
 * Parses a `Retry-After` header (delta-seconds or HTTP-date) into milliseconds,
 * clamped to [minMs, maxMs]; invalid or absent values give `defaultMs`.
 */
function parseRetryAfter(value, nowMs = Date.now()) {
  if (typeof value !== "string") return RETRY_AFTER.defaultMs;
  const text = value.trim();
  let ms;
  if (/^\d+$/.test(text)) {
    ms = Number(text) * 1000;
  } else {
    // An HTTP-date always contains letters (weekday, month); this rules out things like "-5" or "1.5".
    const date = /[A-Za-z]/.test(text) ? Date.parse(text) : Number.NaN;
    if (Number.isNaN(date)) return RETRY_AFTER.defaultMs;
    ms = date - nowMs;
  }
  return Math.min(RETRY_AFTER.maxMs, Math.max(RETRY_AFTER.minMs, ms));
}

function problemCode(body) {
  try {
    const code = JSON.parse(body).code;
    return typeof code === "string" && CODE_PATTERN.test(code) ? code : null;
  } catch {
    return null;
  }
}

/**
 * @param {object} options
 * @param {object} options.config `apiBaseUrl`, `deviceId`, `deviceToken`, `requestTimeoutMs`, `conflictRetryDelayMs`
 * @param {object} [options.httpModule] replaces `http`/`https` (tests)
 * @param {(ms: number) => Promise<void>} [options.sleep] replaces the real wait (tests)
 * @param {() => number} [options.now] clock used for HTTP-date `Retry-After`
 * @param {number} [options.maxResponseBytes] response body cap
 */
function createCheckInClient({
  config, httpModule, sleep = sleepMs, now = Date.now, maxResponseBytes = DEFAULT_MAX_RESPONSE_BYTES,
}) {
  const base = new URL(config.apiBaseUrl);
  const transport = httpModule || (base.protocol === "https:" ? https : http);
  const basePath = base.pathname.replace(/\/+$/, "");
  const timeoutMs = config.requestTimeoutMs ?? 5000;
  const conflictRetryDelayMs = config.conflictRetryDelayMs ?? 500;

  /** One HTTP exchange: resolves with the raw response or an offline marker, never rejects. */
  function exchange(sessionId, qrCredentials) {
    const payload = JSON.stringify({
      type: "QR", qrCredentials, deviceId: config.deviceId, deviceToken: config.deviceToken,
    });
    const options = {
      protocol: base.protocol,
      hostname: base.hostname.replace(/^\[|\]$/g, ""),
      port: base.port || undefined,
      path: `${basePath}${CHECK_IN_PATH(sessionId)}`,
      method: "POST",
      agent: false,
      headers: {
        "Content-Type": "application/json",
        "Content-Length": Buffer.byteLength(payload),
        Accept: "application/json",
      },
    };

    return new Promise((resolve) => {
      let settled = false;
      let request = null;
      const finish = (value) => {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        resolve(value);
      };
      const offline = (reason, errorCode) => finish({ offline: { reason, errorCode } });
      const timer = setTimeout(() => {
        offline("timeout", "ETIMEDOUT");
        if (request) request.destroy();
      }, timeoutMs);

      try {
        request = transport.request(options, (response) => {
          const chunks = [];
          let size = 0;
          response.on("data", (chunk) => {
            size += chunk.length;
            if (size > maxResponseBytes) {
              finish({ status: response.statusCode, headers: response.headers, body: "" });
              response.destroy();
              return;
            }
            chunks.push(chunk);
          });
          response.on("end", () => finish({
            status: response.statusCode,
            headers: response.headers,
            body: Buffer.concat(chunks).toString("utf8"),
          }));
          response.on("error", (e) => offline("network", e.code || "ERROR"));
          response.on("aborted", () => offline("network", "ECONNRESET"));
          response.on("close", () => { if (!response.complete) offline("network", "ECONNRESET"); });
        });
        request.on("error", (e) => offline("network", e.code || "ERROR"));
        request.end(payload);
      } catch (e) {
        offline("network", (e && e.code) || "ERROR");
      }
    });
  }

  function classify(raw) {
    if (raw.offline) {
      return { kind: "offline", reason: raw.offline.reason, errorCode: raw.offline.errorCode };
    }
    const { status } = raw;
    const code = problemCode(raw.body);
    if (status === 201 || status === 200) {
      return { kind: "accepted", status, alreadyRegistered: status === 200 };
    }
    if (status === 429 || status === 503) {
      return {
        kind: status === 429 ? "rate_limited" : "unavailable",
        status,
        code,
        retryAfterMs: parseRetryAfter(raw.headers["retry-after"], now()),
      };
    }
    return { kind: "rejected", status, code };
  }

  /**
   * @param {{sessionId: string, qrCredentials: string}} scan
   * @returns {Promise<object>} a typed result; it never rejects
   */
  async function checkIn({ sessionId, qrCredentials }) {
    let result = classify(await exchange(sessionId, qrCredentials));
    let attempts = 1;
    if (result.kind === "rejected" && result.status === 409 && result.code === "ALREADY_PROCESSING") {
      await sleep(conflictRetryDelayMs);
      result = classify(await exchange(sessionId, qrCredentials));
      attempts = 2;
    }
    return { ...result, attempts };
  }

  return { checkIn };
}

module.exports = { createCheckInClient, parseRetryAfter, RETRY_AFTER, DEFAULT_MAX_RESPONSE_BYTES };
