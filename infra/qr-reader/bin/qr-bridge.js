#!/usr/bin/env node
"use strict";
const { loadConfig, ConfigError } = require("../src/config");
const { createLogger } = require("../src/logger");
const { createCheckInClient } = require("../src/client");
const { createBridge } = require("../src/bridge");
const { createLogNotifier, createCompositeNotifier } = require("../src/notifier");
const { createBuzzer, createProcessRunner } = require("../src/buzzer");
const { GM65Reader } = require("../lib/reader");

/**
 * Entry point of the door bridge (ADR-0050): GM65 reader -> check-in API.
 *
 * Thin wiring only; everything with logic lives in `src/` and is unit-tested
 * without hardware. With `buzzer.enabled` the door also gets a sound per
 * outcome (GPIO buzzer through libgpiod's CLI); a buzzer problem is logged and
 * never affects the check-in. The systemd unit is in `systemd/`.
 *
 * Exit codes: 0 clean shutdown, 1 fatal reader/runtime error,
 * 64 invalid command line, 78 invalid configuration.
 */

const USAGE = `Uso: node bin/qr-bridge.js [--config <ruta>]

Lee los QR del lector GM65 y registra cada ingreso en la API de Menta Dance.

Opciones:
  --config <ruta>   Archivo de configuración JSON (modo 0600).
                    Si se omite se usa la variable de entorno QR_READER_CONFIG.
  --help, -h        Muestra esta ayuda.
`;

const EXIT = { OK: 0, FATAL: 1, USAGE: 64, CONFIG: 78 };

/** @returns {{help: boolean, configPath: string|undefined}} */
function parseArgs(argv) {
  const args = { help: false, configPath: undefined };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === "--help" || arg === "-h") {
      args.help = true;
    } else if (arg === "--config") {
      const value = argv[i + 1];
      if (!value || value.startsWith("--")) throw new Error("--config requiere la ruta del archivo de configuración");
      args.configPath = value;
      i++;
    } else {
      throw new Error(`Opción desconocida: ${arg}`);
    }
  }
  return args;
}

function main(argv = process.argv.slice(2), env = process.env) {
  let args;
  try {
    args = parseArgs(argv);
  } catch (e) {
    process.stderr.write(`${e.message}\n\n${USAGE}`);
    return process.exit(EXIT.USAGE);
  }
  if (args.help) {
    process.stdout.write(USAGE);
    return process.exit(EXIT.OK);
  }

  let config;
  try {
    config = loadConfig(args.configPath, env);
  } catch (e) {
    if (!(e instanceof ConfigError)) throw e;
    createLogger().error("config_error", { msg: e.message });
    return process.exit(EXIT.CONFIG);
  }

  // The token never reaches stdout/stderr: the logger scrubs it from every line.
  const logger = createLogger({ redact: config.redact });
  const client = createCheckInClient({ config });
  const buzzer = config.buzzer.enabled
    ? createBuzzer({ config: config.buzzer, runner: createProcessRunner(), logger })
    : null;
  const logNotifier = createLogNotifier(logger);
  const bridge = createBridge({
    client,
    notifier: buzzer ? createCompositeNotifier([logNotifier, buzzer], logger) : logNotifier,
    logger,
    duplicateWindowMs: config.duplicateWindowMs,
  });
  const reader = new GM65Reader({ device: config.devicePath, bufferTimeout: 2000, reconnectDelay: 3000 });

  const pending = new Set();
  let shuttingDown = false;

  reader.on("open", ({ device, name }) => logger.info("reader_open", { device, name }));
  reader.on("scan", (scan) => {
    const task = bridge.handleScan(scan)
      .catch((e) => logger.error("scan_failed", { error: e && e.name }))
      .finally(() => pending.delete(task));
    pending.add(task);
  });
  // A partial read is discarded; only its length is logged (it may be part of a QR).
  reader.on("timeout", ({ partial }) => logger.warn("reader_partial_discarded", { chars: partial.length }));
  reader.on("reconnecting", ({ device, delay }) => logger.warn("reader_reconnecting", { device, delayMs: delay }));
  reader.on("deviceError", (e) => logger.warn("reader_device_error", { error: e && (e.code || e.name) }));
  reader.on("close", () => logger.info("reader_closed", {}));
  // Fatal for the lib (EACCES on the device): it never retries, so exit and let systemd restart us.
  reader.on("error", (e) => {
    logger.error("reader_fatal", {
      error: e && (e.code || e.name),
      hint: e && e.code === "EACCES" ? "agregá el usuario al grupo input (sudo usermod -aG input <usuario>)" : undefined,
    });
    shutdown(EXIT.FATAL);
  });

  async function shutdown(code) {
    if (shuttingDown) return;
    shuttingDown = true;
    logger.info("shutdown", { inFlight: pending.size });
    reader.stop();
    // Let in-flight check-ins finish (two attempts at most), but never hang the shutdown.
    const graceMs = (config.requestTimeoutMs * 2) + config.conflictRetryDelayMs + 1000;
    let graceTimer;
    const grace = new Promise((resolve) => { graceTimer = setTimeout(resolve, graceMs); });
    await Promise.race([Promise.allSettled([...pending]), grace]);
    clearTimeout(graceTimer);
    // Leave the pin released (buzzer silent) before exiting.
    if (buzzer) await buzzer.close();
    process.exit(code);
  }

  process.on("SIGINT", () => shutdown(EXIT.OK));
  process.on("SIGTERM", () => shutdown(EXIT.OK));
  process.on("unhandledRejection", (reason) => {
    logger.error("unhandled_rejection", { error: reason && reason.name });
  });
  process.on("uncaughtException", (e) => {
    logger.error("uncaught_exception", { error: e && e.name });
    shutdown(EXIT.FATAL);
  });

  // Never print the token: only the path and the device id.
  logger.info("start", {
    config: config.path,
    deviceId: config.deviceId,
    api: config.apiBaseUrl,
    devicePath: config.devicePath || "auto",
    buzzer: config.buzzer.enabled ? `gpio${config.buzzer.line}` : "off",
    node: process.version,
  });
  // Check the GPIO tools now so a missing package or permission shows up at boot, not at the first scan.
  if (buzzer) buzzer.init();
  reader.start();
  return undefined;
}

if (require.main === module) {
  main();
}

module.exports = { parseArgs, USAGE, EXIT };
