"use strict";
const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const { createBridge } = require("../src/bridge");
const { createLogger } = require("../src/logger");
const { createCheckInClient } = require("../src/client");
const { createRedactor } = require("../src/config");
const { startFakeApi, problem } = require("./helpers/fakeApi");

const FAKE_DEVICE_TOKEN = "fake-device-credential-for-unit-tests";
const STUDENT = "11111111-1111-4111-8111-111111111111";
const SESSION = "22222222-2222-4222-8222-222222222222";
const QR = `qr:${STUDENT}:${SESSION}:jti-1:1790000000`;
const QR_2 = `qr:${STUDENT}:${SESSION}:jti-2:1790000000`;
const QR_3 = `qr:${STUDENT}:${SESSION}:jti-3:1790000000`;
const scan = (content, index = 1) => ({ index, timestamp: "2026-12-27T20:00:00.000Z", content, length: content ? content.length : 0, hex: "" });

const ACCEPTED = { kind: "accepted", status: 201, alreadyRegistered: false, attempts: 1 };

/** Everything injected is a recorder, so each test reads what the bridge did. */
function setup({ results = [ACCEPTED], duplicateWindowMs = 2000, clientImpl } = {}) {
  const queue = [...results];
  const calls = [];
  const client = {
    checkIn: clientImpl || (async (args) => {
      calls.push(args);
      return queue.length > 1 ? queue.shift() : queue[0];
    }),
  };
  const notified = [];
  const notifier = { notify: (outcome) => { notified.push(outcome); } };
  const logs = [];
  const logger = {
    info: (event, fields) => logs.push({ level: "info", event, fields }),
    warn: (event, fields) => logs.push({ level: "warn", event, fields }),
    error: (event, fields) => logs.push({ level: "error", event, fields }),
  };
  const clock = { t: Date.parse("2026-12-27T20:00:00Z") };
  const bridge = createBridge({ client, notifier, logger, now: () => clock.t, duplicateWindowMs });
  return { bridge, calls, notified, logs, clock };
}

describe("handleScan — flujo normal", () => {
  it("extrae el sessionId, llama a la API con el texto tal cual y avisa el resultado", async () => {
    const { bridge, calls, notified } = setup();
    const outcome = await bridge.handleScan(scan(QR));
    assert.deepEqual(calls, [{ sessionId: SESSION, qrCredentials: QR }]);
    assert.deepEqual(outcome, { category: "accepted", code: "CHECKED_IN", message: "Ingreso registrado" });
    assert.deepEqual(notified, [outcome]);
  });

  it("200 se avisa como aceptado (ya registrado)", async () => {
    const { bridge } = setup({ results: [{ kind: "accepted", status: 200, alreadyRegistered: true, attempts: 1 }] });
    const outcome = await bridge.handleScan(scan(QR));
    assert.equal(outcome.category, "accepted");
    assert.equal(outcome.code, "ALREADY_CHECKED_IN");
  });

  it("un rechazo de la API se avisa como rechazado con su código", async () => {
    const { bridge, notified } = setup({ results: [{ kind: "rejected", status: 410, code: "EXPIRED_QR_CREDENTIAL", attempts: 1 }] });
    await bridge.handleScan(scan(QR));
    assert.equal(notified[0].category, "rejected");
    assert.equal(notified[0].code, "EXPIRED_QR_CREDENTIAL");
  });

  it("sin conexión se avisa como offline y no se encola nada", async () => {
    const { bridge, calls, notified, clock } = setup({ results: [{ kind: "offline", reason: "network", errorCode: "ECONNREFUSED", attempts: 1 }] });
    await bridge.handleScan(scan(QR));
    clock.t += 60_000;
    assert.equal(notified[0].category, "offline");
    assert.equal(calls.length, 1, "no hay reintento diferido");
  });
});

describe("handleScan — formato inválido", () => {
  for (const content of ["hola", "", "qr:solo:tres:segmentos", `qr:${STUDENT}:../x:jti:1`, undefined, null, 42]) {
    it(`no llama a la API: ${JSON.stringify(content)}`, async () => {
      const { bridge, calls, notified } = setup();
      const outcome = await bridge.handleScan(scan(content));
      assert.equal(calls.length, 0);
      assert.deepEqual(outcome, { category: "rejected", code: "INVALID_QR_FORMAT", message: "QR con formato inválido" });
      assert.deepEqual(notified, [outcome]);
    });
  }

  it("un scan sin objeto tampoco rompe", async () => {
    const { bridge, calls } = setup();
    const outcome = await bridge.handleScan(undefined);
    assert.equal(outcome.code, "INVALID_QR_FORMAT");
    assert.equal(calls.length, 0);
  });
});

describe("handleScan — doble lectura", () => {
  it("un escaneo idéntico dentro de la ventana se ignora: una llamada y un aviso", async () => {
    const { bridge, calls, notified, clock, logs } = setup();
    const first = await bridge.handleScan(scan(QR, 1));
    clock.t += 1999;
    const second = await bridge.handleScan(scan(QR, 2));
    assert.ok(first);
    assert.equal(second, null);
    assert.equal(calls.length, 1);
    assert.equal(notified.length, 1);
    assert.ok(logs.some((l) => l.event === "duplicate_ignored"));
  });

  it("pasada la ventana el mismo QR vuelve a procesarse", async () => {
    const { bridge, calls, clock } = setup();
    await bridge.handleScan(scan(QR));
    clock.t += 2000;
    await bridge.handleScan(scan(QR));
    assert.equal(calls.length, 2);
  });

  it("QR distintos no se pisan entre sí", async () => {
    const { bridge, calls, clock } = setup();
    await bridge.handleScan(scan(QR));
    clock.t += 10;
    await bridge.handleScan(scan(QR_2));
    assert.equal(calls.length, 2);
  });

  it("mientras la llamada del mismo QR sigue en vuelo, el duplicado se ignora aunque pase la ventana", async () => {
    let release;
    const gate = new Promise((resolve) => { release = resolve; });
    const calls = [];
    const { bridge, clock } = setup({
      clientImpl: async (args) => { calls.push(args); await gate; return ACCEPTED; },
    });
    const first = bridge.handleScan(scan(QR));
    clock.t += 10_000;
    const second = await bridge.handleScan(scan(QR));
    assert.equal(second, null);
    release();
    await first;
    assert.equal(calls.length, 1);
  });

  it("un texto inválido repetido también se avisa una sola vez", async () => {
    const { bridge, notified } = setup();
    await bridge.handleScan(scan("basura"));
    await bridge.handleScan(scan("basura"));
    assert.equal(notified.length, 1);
  });

  it("con ventana 0 no hay debounce entre lecturas sucesivas", async () => {
    const { bridge, calls } = setup({ duplicateWindowMs: 0 });
    await bridge.handleScan(scan(QR));
    await bridge.handleScan(scan(QR));
    assert.equal(calls.length, 2);
  });
});

describe("handleScan — límite de la API (Retry-After)", () => {
  const limited = (retryAfterMs, kind = "rate_limited", status = 429) => (
    { kind, status, code: null, retryAfterMs, attempts: 1 }
  );

  it("mientras dura la espera responde en local y no llama a la API", async () => {
    const { bridge, calls, notified, clock } = setup({ results: [limited(5000), ACCEPTED] });
    await bridge.handleScan(scan(QR));
    clock.t += 1000;
    const outcome = await bridge.handleScan(scan(QR_2));
    assert.equal(calls.length, 1);
    assert.deepEqual(outcome, { category: "rejected", code: "RATE_LIMITED_LOCAL", message: "Demasiados intentos, esperá" });
    assert.equal(notified.length, 2);
  });

  it("cumplido el plazo vuelve a llamar a la API", async () => {
    const { bridge, calls, clock } = setup({ results: [limited(5000), ACCEPTED] });
    await bridge.handleScan(scan(QR));
    clock.t += 5000;
    const outcome = await bridge.handleScan(scan(QR_2));
    assert.equal(calls.length, 2);
    assert.equal(outcome.category, "accepted");
  });

  it("un 503 también abre la espera", async () => {
    const { bridge, calls, clock } = setup({ results: [limited(30_000, "unavailable", 503), ACCEPTED] });
    await bridge.handleScan(scan(QR));
    clock.t += 29_999;
    await bridge.handleScan(scan(QR_2));
    assert.equal(calls.length, 1);
    clock.t += 1;
    await bridge.handleScan(scan(QR_3));
    assert.equal(calls.length, 2);
  });

  it("un QR inválido durante la espera sigue diciendo que el formato es inválido", async () => {
    const { bridge } = setup({ results: [limited(5000)] });
    await bridge.handleScan(scan(QR));
    const outcome = await bridge.handleScan(scan("basura"));
    assert.equal(outcome.code, "INVALID_QR_FORMAT");
  });

  it("el resultado del 429 conserva el mensaje con los segundos", async () => {
    const { bridge } = setup({ results: [limited(4200)] });
    const outcome = await bridge.handleScan(scan(QR));
    assert.match(outcome.message, /5 s/);
    assert.equal(outcome.code, "CHECK_IN_RATE_LIMITED");
  });
});

describe("handleScan — robustez", () => {
  it("si el cliente lanza una excepción avisa un rechazo interno y sigue vivo", async () => {
    const { bridge, notified, logs } = setup({ clientImpl: async () => { throw new Error("boom"); } });
    const outcome = await bridge.handleScan(scan(QR));
    assert.equal(outcome.category, "rejected");
    assert.equal(outcome.code, "INTERNAL_ERROR");
    assert.equal(notified.length, 1);
    assert.ok(logs.some((l) => l.level === "error"));
  });

  it("si el notificador lanza una excepción no se propaga", async () => {
    const logs = [];
    const bridge = createBridge({
      client: { checkIn: async () => ACCEPTED },
      notifier: { notify: () => { throw new Error("gpio roto"); } },
      logger: { info: (e, f) => logs.push({ e, f }), warn: (e, f) => logs.push({ e, f }), error: (e, f) => logs.push({ e, f }) },
      now: () => 0,
    });
    const outcome = await bridge.handleScan(scan(QR));
    assert.equal(outcome.category, "accepted");
    assert.ok(logs.some((l) => l.e === "notifier_failed"));
  });

  it("un notificador asíncrono que rechaza tampoco se propaga", async () => {
    const bridge2 = createBridge({
      client: { checkIn: async () => ACCEPTED },
      notifier: { notify: async () => { throw new Error("async"); } },
      logger: { info() {}, warn() {}, error() {} },
      now: () => 0,
    });
    const outcome = await bridge2.handleScan(scan(QR));
    assert.equal(outcome.category, "accepted");
  });
});

describe("registro de eventos (logs)", () => {
  it("cada scan deja una línea con índice, sessionId, categoría, código y una huella corta del QR", async () => {
    const { bridge, logs } = setup();
    await bridge.handleScan(scan(QR, 7));
    const line = logs.find((l) => l.event === "check_in");
    assert.equal(line.level, "info");
    assert.equal(line.fields.index, 7);
    assert.equal(line.fields.session, SESSION);
    assert.equal(line.fields.category, "accepted");
    assert.equal(line.fields.code, "CHECKED_IN");
    const expected = crypto.createHash("sha256").update(QR).digest("hex").slice(0, 8);
    assert.equal(line.fields.qr, expected);
  });

  it("el nivel depende de la categoría: aceptado info, rechazado warn, offline error", async () => {
    for (const [result, level] of [
      [ACCEPTED, "info"],
      [{ kind: "rejected", status: 403, code: "SESSION_CANCELLED", attempts: 1 }, "warn"],
      [{ kind: "offline", reason: "timeout", errorCode: "ETIMEDOUT", attempts: 1 }, "error"],
    ]) {
      const { bridge, logs } = setup({ results: [result] });
      await bridge.handleScan(scan(QR));
      assert.equal(logs.find((l) => l.event === "check_in").level, level);
    }
  });

  it("ningún campo registrado contiene el texto completo del QR ni el alumno", async () => {
    const { bridge, logs } = setup({ results: [{ kind: "rejected", status: 410, code: "EXPIRED_QR_CREDENTIAL", attempts: 1 }] });
    await bridge.handleScan(scan(QR));
    await bridge.handleScan(scan("qr:basura"));
    const dump = JSON.stringify(logs);
    assert.ok(!dump.includes(QR));
    assert.ok(!dump.includes(STUDENT));
    assert.ok(!dump.includes("jti-1"));
    assert.ok(!dump.includes("qr:basura"));
  });

  it("de punta a punta con la API local y el logger real: ni el token ni el QR aparecen en la salida", async () => {
    const api = await startFakeApi((req, body, res, n) => {
      if (n === 1) return problem(res, 401, "INVALID_DEVICE_TOKEN");
      if (n === 2) return problem(res, 429, "CHECK_IN_RATE_LIMITED", { "Retry-After": "9" });
      res.writeHead(500);
      return res.end(`eco del cuerpo: ${body && body.deviceToken} ${body && body.qrCredentials}`);
    });
    try {
      const config = {
        apiBaseUrl: api.url, deviceId: "dev-1", deviceToken: FAKE_DEVICE_TOKEN,
        requestTimeoutMs: 1000, conflictRetryDelayMs: 0,
      };
      const lines = [];
      const sink = (line) => lines.push(line);
      const logger = createLogger({ out: sink, err: sink, redact: createRedactor([config.deviceToken]) });
      const notified = [];
      const bridge = createBridge({
        client: createCheckInClient({ config }),
        notifier: { notify: (o) => notified.push(o) },
        logger,
        duplicateWindowMs: 0,
      });
      await bridge.handleScan(scan(QR, 1));
      await bridge.handleScan(scan(QR_2, 2));
      await bridge.handleScan(scan(QR, 3)); // local rate limit window
      await bridge.handleScan(scan("basura", 4));

      const output = `${lines.join("\n")}\n${JSON.stringify(notified)}`;
      assert.ok(lines.length >= 4);
      assert.ok(!output.includes(FAKE_DEVICE_TOKEN));
      assert.ok(!output.includes(QR));
      assert.ok(!output.includes(QR_2));
      assert.ok(!output.includes(STUDENT));
      assert.equal(api.requests.length, 2, "la tercera lectura se respondió en local");
      assert.deepEqual(notified.map((o) => o.code), ["INVALID_DEVICE_TOKEN", "CHECK_IN_RATE_LIMITED", "RATE_LIMITED_LOCAL", "INVALID_QR_FORMAT"]);
    } finally {
      await api.close();
    }
  });
});
