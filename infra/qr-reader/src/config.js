"use strict";
const fs = require("node:fs");
const util = require("node:util");

/**
 * Loads the bridge configuration from a JSON file (ADR-0050, decision 6).
 *
 * The file holds the device credential, so it must be readable only by its
 * owner (no group/other bits). The loaded object keeps the credential out of
 * `JSON.stringify`, `util.inspect`, `String()` and object spread: it is a
 * non-enumerable property, and the object's string forms are redacted.
 */

const REDACTED = "[REDACTED]";

const DEFAULTS = Object.freeze({
  requestTimeoutMs: 5000,
  conflictRetryDelayMs: 500,
  duplicateWindowMs: 2000,
  devicePath: null,
});

/**
 * Door buzzer (ADR-0050, decision 7). Patterns alternate sound and silence in
 * milliseconds, starting with sound: `[120, 120, 120]` is beep, pause, beep.
 *
 * - accepted: one short beep.
 * - rejected: three short beeps (clearly more than one, even when the GM65's
 *   own decode beep has just sounded).
 * - offline: one long beep (duration, not count, tells it apart from accepted).
 */
const BUZZER_DEFAULTS = Object.freeze({
  enabled: false,
  line: null,
  chip: null,
  activeHigh: true,
  patterns: Object.freeze({
    accepted: Object.freeze([150]),
    rejected: Object.freeze([120, 120, 120, 120, 120]),
    offline: Object.freeze([900]),
  }),
});

const REQUIRED_STRINGS = ["apiBaseUrl", "deviceId", "deviceToken"];
const KNOWN_KEYS = new Set([...REQUIRED_STRINGS, ...Object.keys(DEFAULTS), "buzzer"]);
const BUZZER_KEYS = new Set(["enabled", "line", "chip", "activeHigh", "patterns"]);
const LINE_RANGE = [0, 27]; // BCM numbers of the 40-pin header
const STEP_RANGE = [20, 5000]; // ms of one sound or silence
const MAX_STEPS = 9;
const MAX_PATTERN_MS = 10_000;

// [min, max] in milliseconds for each numeric option.
const NUMERIC_RANGES = {
  requestTimeoutMs: [1, 60_000],
  conflictRetryDelayMs: [0, 10_000],
  duplicateWindowMs: [0, 60_000],
};

const LOOPBACK_HOSTS = new Set(["127.0.0.1", "localhost", "[::1]", "::1"]);

class ConfigError extends Error {
  constructor(message) {
    super(message);
    this.name = "ConfigError";
  }
}

/**
 * Builds a function that masks every occurrence of the given values in a text.
 * @param {Array<unknown>} sensitiveValues values to hide; empty and non-string ones are ignored
 * @returns {(text: unknown) => string}
 */
function createRedactor(sensitiveValues) {
  const patterns = sensitiveValues
    .filter((value) => typeof value === "string" && value.length > 0)
    .map((value) => new RegExp(value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"), "g"));
  return (text) => patterns.reduce((acc, re) => acc.replace(re, REDACTED), String(text));
}

/**
 * @param {string} [configPath] explicit path; wins over the environment variable
 * @param {Record<string, string|undefined>} [env] defaults to `process.env`
 * @returns the immutable configuration
 * @throws {ConfigError} with a Spanish message that never contains the credential
 */
function loadConfig(configPath, env = process.env) {
  const file = configPath || env.QR_READER_CONFIG;
  if (!file) {
    throw new ConfigError(
      "Falta la ruta del archivo de configuración: pasala con --config <ruta> "
      + "o definí la variable de entorno QR_READER_CONFIG.",
    );
  }
  const raw = readRestrictedFile(file);
  const parsed = parseObject(raw, file);
  return buildConfig(parsed, file);
}

function readRestrictedFile(file) {
  let fd;
  try {
    fd = fs.openSync(file, "r");
  } catch (e) {
    if (e.code === "ENOENT") {
      throw new ConfigError(`El archivo de configuración no existe: ${file}`);
    }
    throw new ConfigError(`No se pudo leer el archivo de configuración ${file} (${e.code || "error"}).`);
  }
  try {
    const stat = fs.fstatSync(fd);
    if (!stat.isFile()) {
      throw new ConfigError(`La ruta de configuración no es un archivo regular: ${file}`);
    }
    // Windows has no POSIX modes; the bridge targets a Raspberry Pi (Linux).
    if (process.platform !== "win32" && (stat.mode & 0o077) !== 0) {
      const mode = (stat.mode & 0o777).toString(8).padStart(3, "0");
      throw new ConfigError(
        `El archivo de configuración ${file} tiene permisos demasiado abiertos (${mode}): `
        + "contiene la credencial del lector y solo puede ser legible por su dueño. "
        + `Ejecutá: chmod 600 ${file}`,
      );
    }
    return fs.readFileSync(fd, "utf8");
  } finally {
    fs.closeSync(fd);
  }
}

function parseObject(raw, file) {
  let value;
  try {
    value = JSON.parse(raw);
  } catch {
    // The SyntaxError message may quote a fragment of the file: never forward it.
    throw new ConfigError(`El archivo de configuración ${file} no es un JSON válido.`);
  }
  if (value === null || typeof value !== "object" || Array.isArray(value)) {
    throw new ConfigError(`El archivo de configuración ${file} debe contener un objeto JSON.`);
  }
  return value;
}

function buildConfig(parsed, file) {
  const unknown = Object.keys(parsed).filter((key) => !KNOWN_KEYS.has(key));
  if (unknown.length > 0) {
    throw new ConfigError(`Campos desconocidos en la configuración: ${unknown.join(", ")}.`);
  }
  for (const field of REQUIRED_STRINGS) {
    const value = parsed[field];
    if (typeof value !== "string" || value.trim().length === 0) {
      throw new ConfigError(`Falta el campo "${field}" en la configuración o está vacío (debe ser un texto).`);
    }
  }

  const values = { ...DEFAULTS };
  for (const [key, [min, max]] of Object.entries(NUMERIC_RANGES)) {
    if (parsed[key] === undefined) continue;
    const value = parsed[key];
    if (!Number.isInteger(value) || value < min || value > max) {
      throw new ConfigError(`El campo "${key}" debe ser un entero entre ${min} y ${max} (milisegundos).`);
    }
    values[key] = value;
  }
  if (parsed.devicePath !== undefined) {
    if (typeof parsed.devicePath !== "string" || parsed.devicePath.trim().length === 0) {
      throw new ConfigError('El campo "devicePath" debe ser un texto no vacío (ej. /dev/input/event4).');
    }
    values.devicePath = parsed.devicePath;
  }

  const config = {
    apiBaseUrl: normalizeBaseUrl(parsed.apiBaseUrl),
    deviceId: parsed.deviceId,
    ...values,
    buzzer: buildBuzzer(parsed.buzzer),
    path: file,
  };
  const redactedView = () => ({ ...config, deviceToken: REDACTED });
  const hidden = (value) => ({ value, enumerable: false });
  Object.defineProperties(config, {
    deviceToken: hidden(parsed.deviceToken),
    redact: hidden(createRedactor([parsed.deviceToken])),
    toJSON: hidden(redactedView),
    toString: hidden(() => `[Config ${util.inspect(redactedView())}]`),
    [util.inspect.custom]: hidden(redactedView),
  });
  return Object.freeze(config);
}

const isPlainObject = (value) => value !== null && typeof value === "object" && !Array.isArray(value);
const isBoolean = (value) => typeof value === "boolean";

function buildBuzzer(raw) {
  if (raw === undefined) return freezeBuzzer({ ...BUZZER_DEFAULTS });
  if (!isPlainObject(raw)) {
    throw new ConfigError('El campo "buzzer" debe ser un objeto (ej. {"enabled": true, "line": 17}).');
  }
  const unknown = Object.keys(raw).filter((key) => !BUZZER_KEYS.has(key));
  if (unknown.length > 0) {
    throw new ConfigError(`Campos desconocidos en "buzzer": ${unknown.join(", ")}.`);
  }
  for (const key of ["enabled", "activeHigh"]) {
    if (raw[key] !== undefined && !isBoolean(raw[key])) {
      throw new ConfigError(`El campo "buzzer.${key}" debe ser true o false.`);
    }
  }
  const buzzer = {
    enabled: raw.enabled === undefined ? BUZZER_DEFAULTS.enabled : raw.enabled,
    line: buildLine(raw.line),
    chip: buildChip(raw.chip),
    activeHigh: raw.activeHigh === undefined ? BUZZER_DEFAULTS.activeHigh : raw.activeHigh,
    patterns: buildPatterns(raw.patterns),
  };
  if (buzzer.enabled && buzzer.line === null) {
    throw new ConfigError(
      'Falta "buzzer.line": es obligatorio con el zumbador activado (número BCM del GPIO, ej. 17).',
    );
  }
  return freezeBuzzer(buzzer);
}

function freezeBuzzer(buzzer) {
  const patterns = Object.fromEntries(
    Object.entries(buzzer.patterns).map(([name, steps]) => [name, Object.freeze([...steps])]),
  );
  return Object.freeze({ ...buzzer, patterns: Object.freeze(patterns) });
}

function buildLine(value) {
  if (value === undefined) return BUZZER_DEFAULTS.line;
  const [min, max] = LINE_RANGE;
  if (!Number.isInteger(value)) {
    throw new ConfigError(`El campo "buzzer.line" debe ser un número entero (número BCM del GPIO, entre ${min} y ${max}).`);
  }
  if (value < min || value > max) {
    throw new ConfigError(`El campo "buzzer.line" debe estar entre ${min} y ${max} (número BCM del GPIO del header).`);
  }
  return value;
}

/** Accepts `4`, `"4"`, `"gpiochip4"` and `"/dev/gpiochip4"`; always yields `gpiochipN` (or null). */
function buildChip(value) {
  if (value === undefined || value === null) return BUZZER_DEFAULTS.chip;
  const match = typeof value === "string"
    ? /^(?:\/dev\/)?(?:gpiochip)?(\d{1,3})$/.exec(value)
    : null;
  if (!match) {
    throw new ConfigError(
      'El campo "buzzer.chip" debe ser el chip GPIO, por ejemplo "gpiochip4" (mirá la salida de gpiodetect).',
    );
  }
  return `gpiochip${Number(match[1])}`;
}

function buildPatterns(raw) {
  const patterns = { ...BUZZER_DEFAULTS.patterns };
  if (raw === undefined) return patterns;
  if (!isPlainObject(raw)) {
    throw new ConfigError('El campo "buzzer.patterns" debe ser un objeto con las categorías accepted, rejected u offline.');
  }
  const unknown = Object.keys(raw).filter((key) => !(key in BUZZER_DEFAULTS.patterns));
  if (unknown.length > 0) {
    throw new ConfigError(`Categorías desconocidas en "buzzer.patterns": ${unknown.join(", ")} (válidas: accepted, rejected, offline).`);
  }
  for (const [name, steps] of Object.entries(raw)) {
    patterns[name] = validatePattern(name, steps);
  }
  return patterns;
}

function validatePattern(name, steps) {
  const field = `buzzer.patterns.${name}`;
  const [min, max] = STEP_RANGE;
  if (!Array.isArray(steps) || steps.length === 0) {
    throw new ConfigError(`El campo "${field}" debe ser una lista no vacía de milisegundos (sonido, silencio, sonido...).`);
  }
  if (steps.length > MAX_STEPS) {
    throw new ConfigError(`El campo "${field}" admite como máximo ${MAX_STEPS} pasos.`);
  }
  if (steps.length % 2 === 0) {
    throw new ConfigError(`El campo "${field}" debe tener una cantidad impar de pasos: alterna sonido y silencio y termina en sonido.`);
  }
  if (!steps.every(Number.isInteger)) {
    throw new ConfigError(`El campo "${field}" solo admite números enteros (milisegundos).`);
  }
  if (steps.some((ms) => ms < min || ms > max)) {
    throw new ConfigError(`Cada paso de "${field}" debe estar entre ${min} y ${max} milisegundos.`);
  }
  if (steps.reduce((a, b) => a + b, 0) > MAX_PATTERN_MS) {
    throw new ConfigError(`El patrón "${field}" no puede durar más de ${MAX_PATTERN_MS} milisegundos en total.`);
  }
  return steps;
}

function normalizeBaseUrl(text) {
  let url;
  try {
    url = new URL(text.trim());
  } catch {
    throw new ConfigError('El campo "apiBaseUrl" no es una URL válida (ej. https://api.example.com).');
  }
  const loopback = LOOPBACK_HOSTS.has(url.hostname);
  if (url.protocol !== "https:" && !(url.protocol === "http:" && loopback)) {
    throw new ConfigError(
      'El campo "apiBaseUrl" debe usar https (http solo se admite para 127.0.0.1, localhost o ::1).',
    );
  }
  if (url.username || url.password || url.search || url.hash) {
    throw new ConfigError('El campo "apiBaseUrl" no debe incluir usuario, contraseña, query ni fragmento.');
  }
  return `${url.origin}${url.pathname.replace(/\/+$/, "")}`;
}

module.exports = { loadConfig, createRedactor, ConfigError, REDACTED, DEFAULTS, BUZZER_DEFAULTS };
