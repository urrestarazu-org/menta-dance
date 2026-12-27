"use strict";
const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const {
  toOutcome, invalidFormatOutcome, locallyRateLimitedOutcome, CATEGORIES,
} = require("../src/outcome");

const rejected = (status, code) => ({ kind: "rejected", status, code });

describe("toOutcome — aceptados", () => {
  it("201: ingreso registrado", () => {
    const o = toOutcome({ kind: "accepted", status: 201, alreadyRegistered: false });
    assert.deepEqual(o, { category: "accepted", code: "CHECKED_IN", message: "Ingreso registrado" });
  });

  it("200: replay idempotente, ya registrado", () => {
    const o = toOutcome({ kind: "accepted", status: 200, alreadyRegistered: true });
    assert.deepEqual(o, {
      category: "accepted", code: "ALREADY_CHECKED_IN", message: "El ingreso ya estaba registrado",
    });
  });
});

describe("toOutcome — rechazos por código de la API", () => {
  const cases = [
    [403, "CAPACITY_ASSIGNMENT_REQUIRED", /cupo confirmado/i],
    [400, "INVALID_QR_CREDENTIAL", /QR inválido/i],
    [410, "EXPIRED_QR_CREDENTIAL", /QR vencido/i],
    [403, "OUTSIDE_CHECK_IN_WINDOW", /fuera del horario/i],
    [403, "SESSION_CANCELLED", /cancelada/i],
    [404, "SESSION_NOT_FOUND", /no existe/i],
    [401, "INVALID_DEVICE_TOKEN", /credencial del lector inválida/i],
    [401, "DEVICE_REVOKED", /revocado/i],
    [401, "DEVICE_EXPIRED", /venció/i],
    [409, "ALREADY_PROCESSING", /procesando/i],
    [400, "INVALID_REQUEST", /datos inválidos/i],
  ];

  for (const [status, code, message] of cases) {
    it(`${status} ${code}`, () => {
      const o = toOutcome(rejected(status, code));
      assert.equal(o.category, "rejected");
      assert.equal(o.code, code);
      assert.match(o.message, message);
    });
  }

  it("todos los mensajes están en español y no vacíos", () => {
    for (const [status, code] of cases) {
      const o = toOutcome(rejected(status, code));
      assert.ok(o.message.length > 10);
    }
  });
});

describe("toOutcome — 429 y 503", () => {
  it("429 muestra cuántos segundos esperar (redondeado hacia arriba)", () => {
    const o = toOutcome({
      kind: "rate_limited", status: 429, code: "CHECK_IN_RATE_LIMITED", retryAfterMs: 1500,
    });
    assert.equal(o.category, "rejected");
    assert.equal(o.code, "CHECK_IN_RATE_LIMITED");
    assert.match(o.message, /Demasiados intentos/);
    assert.match(o.message, /2 s/);
    assert.equal(o.retryAfterMs, 1500);
  });

  it("429 sin código usa un código propio", () => {
    const o = toOutcome({ kind: "rate_limited", status: 429, code: null, retryAfterMs: 30_000 });
    assert.equal(o.code, "CHECK_IN_RATE_LIMITED");
    assert.match(o.message, /30 s/);
  });

  it("503 indica servicio no disponible y los segundos de espera", () => {
    const o = toOutcome({
      kind: "unavailable", status: 503, code: "CHECK_IN_DEGRADED", retryAfterMs: 30_000,
    });
    assert.equal(o.category, "rejected");
    assert.equal(o.code, "CHECK_IN_DEGRADED");
    assert.match(o.message, /no disponible/i);
    assert.match(o.message, /30 s/);
    assert.equal(o.retryAfterMs, 30_000);
  });

  it("503 sin código usa un código propio", () => {
    const o = toOutcome({ kind: "unavailable", status: 503, code: null, retryAfterMs: 1000 });
    assert.equal(o.code, "CHECK_IN_DEGRADED");
  });
});

describe("toOutcome — sin conexión", () => {
  for (const reason of ["network", "timeout"]) {
    it(`offline (${reason}): avisa que NO se registró y manda a recepción`, () => {
      const o = toOutcome({ kind: "offline", reason, errorCode: "ECONNREFUSED" });
      assert.equal(o.category, "offline");
      assert.equal(o.code, "OFFLINE");
      assert.match(o.message, /sin conexión/i);
      assert.match(o.message, /no se registró/i);
      assert.match(o.message, /recepción/i);
    });
  }
});

describe("toOutcome — respuestas desconocidas", () => {
  it("código desconocido: rechazado, mensaje genérico con el código y el estado", () => {
    const o = toOutcome(rejected(418, "TEAPOT"));
    assert.equal(o.category, "rejected");
    assert.equal(o.code, "TEAPOT");
    assert.match(o.message, /respuesta inesperada/i);
    assert.match(o.message, /418/);
    assert.match(o.message, /TEAPOT/);
  });

  it("sin código: se usa HTTP_<estado>", () => {
    const o = toOutcome(rejected(500, null));
    assert.equal(o.category, "rejected");
    assert.equal(o.code, "HTTP_500");
    assert.match(o.message, /500/);
  });

  it("redirecciones tampoco se siguen: rechazado", () => {
    const o = toOutcome(rejected(302, null));
    assert.equal(o.code, "HTTP_302");
  });

  it("un resultado que no existe en el contrato no revienta", () => {
    for (const result of [null, undefined, {}, { kind: "otra-cosa" }]) {
      const o = toOutcome(result);
      assert.equal(o.category, "rejected");
      assert.equal(o.code, "INTERNAL_ERROR");
    }
  });
});

describe("resultados locales del puente", () => {
  it("QR con formato inválido", () => {
    assert.deepEqual(invalidFormatOutcome(), {
      category: "rejected", code: "INVALID_QR_FORMAT", message: "QR con formato inválido",
    });
  });

  it("demasiados intentos (ventana local)", () => {
    assert.deepEqual(locallyRateLimitedOutcome(), {
      category: "rejected", code: "RATE_LIMITED_LOCAL", message: "Demasiados intentos, esperá",
    });
  });

  it("solo existen tres categorías", () => {
    assert.deepEqual([...CATEGORIES].sort(), ["accepted", "offline", "rejected"]);
  });
});
