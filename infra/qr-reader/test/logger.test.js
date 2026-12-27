"use strict";
const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const { createLogger, formatLine } = require("../src/logger");
const { createLogNotifier } = require("../src/notifier");

const FIXED = Date.parse("2026-12-27T20:15:30.123Z");

function capture(options = {}) {
  const out = [];
  const err = [];
  const logger = createLogger({
    out: (line) => out.push(line),
    err: (line) => err.push(line),
    now: () => FIXED,
    ...options,
  });
  return { logger, out, err };
}

describe("formatLine", () => {
  it("escribe ts, level y event primero y luego los campos como clave=valor", () => {
    const line = formatLine(FIXED, "info", "check_in", { category: "accepted", code: "CHECKED_IN", index: 3 });
    assert.equal(
      line,
      "ts=2026-12-27T20:15:30.123Z level=info event=check_in category=accepted code=CHECKED_IN index=3",
    );
  });

  it("omite campos null o undefined", () => {
    const line = formatLine(FIXED, "info", "x", { a: null, b: undefined, c: 0, d: false });
    assert.equal(line, "ts=2026-12-27T20:15:30.123Z level=info event=x c=0 d=false");
  });

  it("entrecomilla valores con espacios, comillas o signo igual", () => {
    const line = formatLine(FIXED, "warn", "x", { msg: "QR con formato inválido", eq: "a=b", q: 'di"ce' });
    assert.ok(line.includes('msg="QR con formato inválido"'));
    assert.ok(line.includes('eq="a=b"'));
    assert.ok(line.includes('q="di\\"ce"'));
  });

  it("un valor con saltos de línea no puede fabricar una segunda línea de log", () => {
    const line = formatLine(FIXED, "info", "x", { msg: "uno\nts=falso level=error\r\nfin" });
    assert.ok(!/[\r\n]/.test(line));
  });

  it("neutraliza claves con caracteres raros", () => {
    const line = formatLine(FIXED, "info", "x", { "mala clave\n=": "v" });
    assert.ok(!/[\r\n]/.test(line));
    assert.ok(!line.includes("mala clave"));
  });
});

describe("createLogger", () => {
  it("info va a la salida estándar; warn y error a la de errores", () => {
    const { logger, out, err } = capture();
    logger.info("a", {});
    logger.warn("b", {});
    logger.error("c", {});
    assert.equal(out.length, 1);
    assert.equal(err.length, 2);
    assert.match(out[0], /level=info event=a/);
    assert.match(err[0], /level=warn event=b/);
    assert.match(err[1], /level=error event=c/);
  });

  it("cada llamada produce exactamente una línea", () => {
    const { logger, out } = capture();
    logger.info("a", { msg: "hola" });
    assert.equal(out.length, 1);
    assert.ok(!out[0].includes("\n"));
  });

  it("enmascara los valores sensibles aunque lleguen por un campo", () => {
    const { logger, out, err } = capture({ redact: (text) => text.replaceAll("fake-secret", "[REDACTED]") });
    logger.info("a", { msg: "contiene fake-secret adentro" });
    logger.error("b", { detail: "otra vez fake-secret" });
    assert.ok(![...out, ...err].join("").includes("fake-secret"));
    assert.ok(out[0].includes("[REDACTED]"));
  });

  it("usa la fecha actual por defecto", () => {
    const lines = [];
    const logger = createLogger({ out: (l) => lines.push(l), err: (l) => lines.push(l) });
    logger.info("a", {});
    assert.match(lines[0], /^ts=\d{4}-\d{2}-\d{2}T/);
  });
});

describe("createLogNotifier", () => {
  it("escribe el mensaje en español con el nivel según la categoría", () => {
    const { logger, out, err } = capture();
    const notifier = createLogNotifier(logger);
    notifier.notify({ category: "accepted", code: "CHECKED_IN", message: "Ingreso registrado" });
    notifier.notify({ category: "rejected", code: "SESSION_CANCELLED", message: "La clase fue cancelada" });
    notifier.notify({ category: "offline", code: "OFFLINE", message: "Sin conexión" });
    assert.match(out[0], /event=notify category=accepted code=CHECKED_IN msg="Ingreso registrado"/);
    assert.match(err[0], /level=warn event=notify category=rejected code=SESSION_CANCELLED/);
    assert.match(err[1], /level=error event=notify category=offline code=OFFLINE/);
  });
});
