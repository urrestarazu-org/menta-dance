"use strict";

/**
 * One-line `key=value` logger, friendly to journald/grep.
 *
 *   ts=2026-12-27T20:15:30.123Z level=info event=check_in category=accepted code=CHECKED_IN
 *
 * `info` goes to stdout; `warn` and `error` go to stderr. Values that could
 * break the format (spaces, quotes, `=`, newlines) are JSON-quoted, so a field
 * can never forge a second log line. `redact` is a last line of defence: it
 * scrubs the finished line (e.g. the device token) before it is written.
 */

const BARE_VALUE = /^[A-Za-z0-9_.:/@+-]+$/;

function formatValue(value) {
  const text = String(value);
  return BARE_VALUE.test(text) ? text : JSON.stringify(text);
}

function formatLine(timestampMs, level, event, fields = {}) {
  const parts = [`ts=${new Date(timestampMs).toISOString()}`, `level=${level}`, `event=${formatValue(event)}`];
  for (const [rawKey, value] of Object.entries(fields)) {
    if (value === null || value === undefined) continue;
    const key = rawKey.replace(/[^A-Za-z0-9_.-]/g, "");
    if (key.length === 0) continue;
    parts.push(`${key}=${formatValue(value)}`);
  }
  return parts.join(" ");
}

/**
 * @param {object} [options]
 * @param {(line: string) => void} [options.out] receives `info` lines (default: stdout)
 * @param {(line: string) => void} [options.err] receives `warn`/`error` lines (default: stderr)
 * @param {() => number} [options.now] clock in epoch milliseconds
 * @param {(text: string) => string} [options.redact] scrubs sensitive values from each line
 */
function createLogger({
  out = (line) => process.stdout.write(`${line}\n`),
  err = (line) => process.stderr.write(`${line}\n`),
  now = Date.now,
  redact = (text) => text,
} = {}) {
  const write = (sink, level) => (event, fields) => sink(redact(formatLine(now(), level, event, fields)));
  return {
    info: write(out, "info"),
    warn: write(err, "warn"),
    error: write(err, "error"),
  };
}

module.exports = { createLogger, formatLine };
