"use strict";
const { describe, it, mock } = require("node:test");
const assert = require("node:assert/strict");
const http = require("node:http");
const https = require("node:https");
const { createCheckInClient, parseRetryAfter, RETRY_AFTER } = require("../src/client");
const { startFakeApi, problem, closedPort } = require("./helpers/fakeApi");

const FAKE_DEVICE_TOKEN = "fake-device-credential-for-unit-tests";
const DEVICE_ID = "33333333-3333-4333-8333-333333333333";
const SESSION = "22222222-2222-4222-8222-222222222222";
const QR = `qr:11111111-1111-4111-8111-111111111111:${SESSION}:jti-1:1790000000`;

function configFor(apiBaseUrl, overrides = {}) {
  return {
    apiBaseUrl,
    deviceId: DEVICE_ID,
    deviceToken: FAKE_DEVICE_TOKEN,
    requestTimeoutMs: 2000,
    conflictRetryDelayMs: 0,
    ...overrides,
  };
}

/** Starts an API, runs `fn` and always shuts it down. */
async function withApi(respond, fn) {
  const api = await startFakeApi(respond);
  try {
    return await fn(api);
  } finally {
    await api.close();
  }
}

const created = (res) => {
  res.writeHead(201, { "Content-Type": "application/json" });
  res.end(JSON.stringify({ attendanceId: "a", recordedAt: "2026-12-27T20:00:00Z", kind: "QR" }));
};

describe("checkIn — contrato del request", () => {
  it("hace POST a la ruta del check-in con el cuerpo exacto y sin cabeceras de autenticación", async () => {
    await withApi((req, body, res) => created(res), async (api) => {
      const client = createCheckInClient({ config: configFor(api.url) });
      await client.checkIn({ sessionId: SESSION, qrCredentials: QR });

      assert.equal(api.requests.length, 1);
      const [request] = api.requests;
      assert.equal(request.method, "POST");
      assert.equal(request.url, `/api/v1/physical/sessions/${SESSION}/check-ins`);
      assert.equal(request.headers["content-type"], "application/json");
      assert.deepEqual(request.body, {
        type: "QR", qrCredentials: QR, deviceId: DEVICE_ID, deviceToken: FAKE_DEVICE_TOKEN,
      });
      assert.deepEqual(Object.keys(request.body), ["type", "qrCredentials", "deviceId", "deviceToken"]);
      const allowed = new Set(["host", "connection", "content-type", "content-length", "accept"]);
      for (const name of Object.keys(request.headers)) {
        assert.ok(allowed.has(name), `cabecera inesperada: ${name}`);
      }
      assert.equal(request.headers.authorization, undefined);
      assert.equal(request.headers.cookie, undefined);
    });
  });

  it("envía el texto del QR tal cual, sin modificarlo", async () => {
    await withApi((req, body, res) => created(res), async (api) => {
      const client = createCheckInClient({ config: configFor(api.url) });
      const odd = `${QR}"\\ñ`;
      await client.checkIn({ sessionId: SESSION, qrCredentials: odd });
      assert.equal(api.requests[0].body.qrCredentials, odd);
    });
  });

  it("codifica el sessionId en la ruta: un valor hostil no puede alterarla", async () => {
    await withApi((req, body, res) => created(res), async (api) => {
      const client = createCheckInClient({ config: configFor(api.url) });
      await client.checkIn({ sessionId: "../admin?x=1#y", qrCredentials: QR });
      assert.equal(
        api.requests[0].url,
        "/api/v1/physical/sessions/..%2Fadmin%3Fx%3D1%23y/check-ins",
      );
    });
  });

  it("respeta un prefijo de ruta en apiBaseUrl", async () => {
    await withApi((req, body, res) => created(res), async (api) => {
      const client = createCheckInClient({ config: configFor(`${api.url}/menta`) });
      await client.checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.equal(api.requests[0].url, `/menta/api/v1/physical/sessions/${SESSION}/check-ins`);
    });
  });

  it("usa el módulo https para una URL https y http para una http", async () => {
    const fakeRequest = () => {
      const { EventEmitter } = require("node:events");
      const req = new EventEmitter();
      req.end = () => setImmediate(() => req.emit("error", Object.assign(new Error("x"), { code: "ECONNREFUSED" })));
      req.destroy = () => {};
      return req;
    };
    const httpsMock = mock.method(https, "request", fakeRequest);
    const httpMock = mock.method(http, "request", fakeRequest);
    try {
      await createCheckInClient({ config: configFor("https://api.example.test/") })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      await createCheckInClient({ config: configFor("http://127.0.0.1:9") })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.equal(httpsMock.mock.callCount(), 1);
      assert.equal(httpMock.mock.callCount(), 1);
      const options = httpsMock.mock.calls[0].arguments[0];
      assert.equal(options.hostname, "api.example.test");
      assert.equal(options.method, "POST");
      assert.equal(options.agent, false);
    } finally {
      httpsMock.mock.restore();
      httpMock.mock.restore();
    }
  });

  it("acepta un httpModule inyectado", async () => {
    const calls = [];
    const httpModule = {
      request(options) {
        calls.push(options);
        const { EventEmitter } = require("node:events");
        const req = new EventEmitter();
        req.end = () => setImmediate(() => req.emit("error", Object.assign(new Error("x"), { code: "ECONNRESET" })));
        req.destroy = () => {};
        return req;
      },
    };
    const result = await createCheckInClient({ config: configFor("https://api.example.test"), httpModule })
      .checkIn({ sessionId: SESSION, qrCredentials: QR });
    assert.equal(calls.length, 1);
    assert.equal(result.kind, "offline");
    assert.equal(result.errorCode, "ECONNRESET");
  });
});

describe("checkIn — respuestas aceptadas", () => {
  it("201 es aceptado y nuevo", async () => {
    await withApi((req, body, res) => created(res), async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url) })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.deepEqual(result, { kind: "accepted", status: 201, alreadyRegistered: false, attempts: 1 });
    });
  });

  it("200 es aceptado como replay idempotente", async () => {
    await withApi((req, body, res) => {
      res.writeHead(200, { "Content-Type": "application/json" });
      res.end("{}");
    }, async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url) })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.deepEqual(result, { kind: "accepted", status: 200, alreadyRegistered: true, attempts: 1 });
    });
  });

  it("un 201 con cuerpo enorme sigue siendo aceptado", async () => {
    await withApi((req, body, res) => {
      res.writeHead(201, { "Content-Type": "application/json" });
      res.end("x".repeat(200_000));
    }, async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url), maxResponseBytes: 1024 })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.equal(result.kind, "accepted");
    });
  });

  it("un 2xx fuera del contrato (204) no se considera aceptado", async () => {
    await withApi((req, body, res) => { res.writeHead(204); res.end(); }, async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url) })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.equal(result.kind, "rejected");
      assert.equal(result.status, 204);
    });
  });
});

describe("checkIn — rechazos de la API", () => {
  const cases = [
    [400, "INVALID_QR_CREDENTIAL"], [400, "INVALID_REQUEST"],
    [401, "INVALID_DEVICE_TOKEN"], [401, "DEVICE_REVOKED"], [401, "DEVICE_EXPIRED"],
    [403, "CAPACITY_ASSIGNMENT_REQUIRED"], [403, "OUTSIDE_CHECK_IN_WINDOW"], [403, "SESSION_CANCELLED"],
    [404, "SESSION_NOT_FOUND"], [410, "EXPIRED_QR_CREDENTIAL"], [409, "SESSION_NOT_ACTIVE"],
    [500, "INTERNAL_ERROR"],
  ];

  for (const [status, code] of cases) {
    it(`${status} ${code} devuelve el estado y el código del problem+json`, async () => {
      await withApi((req, body, res) => problem(res, status, code), async (api) => {
        const result = await createCheckInClient({ config: configFor(api.url) })
          .checkIn({ sessionId: SESSION, qrCredentials: QR });
        assert.deepEqual(result, { kind: "rejected", status, code, attempts: 1 });
        assert.equal(api.requests.length, 1, "solo ALREADY_PROCESSING se reintenta");
      });
    });
  }

  it("un cuerpo que no es JSON deja el código en null", async () => {
    await withApi((req, body, res) => { res.writeHead(502); res.end("<html>Bad Gateway</html>"); }, async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url) })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.deepEqual(result, { kind: "rejected", status: 502, code: null, attempts: 1 });
    });
  });

  it("un código con formato raro (posible inyección en el log) se descarta", async () => {
    for (const code of ["lower_case", "TOO_LONG_".repeat(20), "CON ESPACIO", "A\nB", 42]) {
      await withApi((req, body, res) => {
        res.writeHead(400, { "Content-Type": "application/problem+json" });
        res.end(JSON.stringify({ code }));
      }, async (api) => {
        const result = await createCheckInClient({ config: configFor(api.url) })
          .checkIn({ sessionId: SESSION, qrCredentials: QR });
        assert.equal(result.code, null, String(code));
      });
    }
  });

  it("un cuerpo de error enorme se corta y no se interpreta", async () => {
    await withApi((req, body, res) => {
      res.writeHead(500);
      res.end(JSON.stringify({ code: "BIG_BODY", pad: "x".repeat(200_000) }));
    }, async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url), maxResponseBytes: 1024 })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.deepEqual(result, { kind: "rejected", status: 500, code: null, attempts: 1 });
    });
  });

  it("no sigue redirecciones: devuelve el 3xx como rechazo y no toca el destino", async () => {
    await withApi((req, body, res) => created(res), async (target) => {
      await withApi((req, body, res) => {
        res.writeHead(307, { Location: `${target.url}/robado` });
        res.end();
      }, async (api) => {
        const result = await createCheckInClient({ config: configFor(api.url) })
          .checkIn({ sessionId: SESSION, qrCredentials: QR });
        assert.deepEqual(result, { kind: "rejected", status: 307, code: null, attempts: 1 });
        assert.equal(target.requests.length, 0);
      });
    });
  });

  it("ningún resultado contiene la credencial del dispositivo", async () => {
    await withApi((req, body, res) => problem(res, 401, "INVALID_DEVICE_TOKEN"), async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url) })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.ok(!JSON.stringify(result).includes(FAKE_DEVICE_TOKEN));
    });
  });
});

describe("checkIn — 409 ALREADY_PROCESSING", () => {
  it("reintenta una sola vez tras la espera configurada y devuelve el segundo resultado", async () => {
    const sleeps = [];
    await withApi((req, body, res, n) => (n === 1 ? problem(res, 409, "ALREADY_PROCESSING") : created(res)), async (api) => {
      const client = createCheckInClient({
        config: configFor(api.url, { conflictRetryDelayMs: 321 }),
        sleep: async (ms) => { sleeps.push(ms); },
      });
      const result = await client.checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.deepEqual(result, { kind: "accepted", status: 201, alreadyRegistered: false, attempts: 2 });
      assert.equal(api.requests.length, 2);
      assert.deepEqual(sleeps, [321]);
      assert.deepEqual(api.requests[0].body, api.requests[1].body);
    });
  });

  it("si el segundo intento también es 409 se rinde: no hay un tercero", async () => {
    await withApi((req, body, res) => problem(res, 409, "ALREADY_PROCESSING"), async (api) => {
      const client = createCheckInClient({ config: configFor(api.url), sleep: async () => {} });
      const result = await client.checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.deepEqual(result, { kind: "rejected", status: 409, code: "ALREADY_PROCESSING", attempts: 2 });
      assert.equal(api.requests.length, 2);
    });
  });

  it("el reintento puede terminar en cualquier otro resultado (ej. 429)", async () => {
    await withApi((req, body, res, n) => (
      n === 1 ? problem(res, 409, "ALREADY_PROCESSING") : problem(res, 429, "CHECK_IN_RATE_LIMITED", { "Retry-After": "3" })
    ), async (api) => {
      const client = createCheckInClient({ config: configFor(api.url), sleep: async () => {} });
      const result = await client.checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.equal(result.kind, "rate_limited");
      assert.equal(result.retryAfterMs, 3000);
      assert.equal(result.attempts, 2);
    });
  });

  it("usa la espera real por defecto (setTimeout) sin colgarse", async () => {
    await withApi((req, body, res, n) => (n === 1 ? problem(res, 409, "ALREADY_PROCESSING") : created(res)), async (api) => {
      const client = createCheckInClient({ config: configFor(api.url, { conflictRetryDelayMs: 5 }) });
      const result = await client.checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.equal(result.kind, "accepted");
    });
  });
});

describe("checkIn — 429 y 503 con Retry-After", () => {
  it("429 con segundos: tipado, con retryAfterMs, sin bucle", async () => {
    await withApi((req, body, res) => problem(res, 429, "CHECK_IN_RATE_LIMITED", { "Retry-After": "7" }), async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url) })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.deepEqual(result, {
        kind: "rate_limited", status: 429, code: "CHECK_IN_RATE_LIMITED", retryAfterMs: 7000, attempts: 1,
      });
      assert.equal(api.requests.length, 1);
    });
  });

  it("503 con segundos", async () => {
    await withApi((req, body, res) => problem(res, 503, "CHECK_IN_DEGRADED", { "Retry-After": "30" }), async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url) })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.deepEqual(result, {
        kind: "unavailable", status: 503, code: "CHECK_IN_DEGRADED", retryAfterMs: 30_000, attempts: 1,
      });
      assert.equal(api.requests.length, 1);
    });
  });

  it("Retry-After como fecha HTTP se convierte a milisegundos con el reloj inyectado", async () => {
    const now = Date.parse("2026-12-27T20:00:00Z");
    await withApi((req, body, res) => problem(res, 429, "CHECK_IN_RATE_LIMITED", {
      "Retry-After": new Date(now + 12_000).toUTCString(),
    }), async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url), now: () => now })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.equal(result.retryAfterMs, 12_000);
    });
  });

  it("sin cabecera Retry-After usa el valor por defecto", async () => {
    await withApi((req, body, res) => problem(res, 503, "CHECK_IN_DEGRADED"), async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url) })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.equal(result.retryAfterMs, RETRY_AFTER.defaultMs);
    });
  });

  it("429 sin cuerpo problem+json igual se tipa por el estado", async () => {
    await withApi((req, body, res) => { res.writeHead(429, { "Retry-After": "2" }); res.end(); }, async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url) })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.deepEqual(result, {
        kind: "rate_limited", status: 429, code: null, retryAfterMs: 2000, attempts: 1,
      });
    });
  });
});

describe("parseRetryAfter", () => {
  const now = Date.parse("2026-12-27T20:00:00Z");

  it("segundos enteros", () => {
    assert.equal(parseRetryAfter("5", now), 5000);
    assert.equal(parseRetryAfter(" 5 ", now), 5000);
  });

  it("fecha HTTP futura y pasada", () => {
    assert.equal(parseRetryAfter(new Date(now + 20_000).toUTCString(), now), 20_000);
    assert.equal(parseRetryAfter(new Date(now - 20_000).toUTCString(), now), RETRY_AFTER.minMs);
  });

  it("recorta al mínimo y al máximo", () => {
    assert.equal(parseRetryAfter("0", now), RETRY_AFTER.minMs);
    assert.equal(parseRetryAfter("99999999", now), RETRY_AFTER.maxMs);
    assert.equal(parseRetryAfter(new Date(now + 86_400_000).toUTCString(), now), RETRY_AFTER.maxMs);
  });

  it("valores inválidos o ausentes devuelven el valor por defecto", () => {
    for (const value of [undefined, null, "", "abc", "-5", "1.5", "1e3", "NaN", "Infinity", ["1", "2"]]) {
      assert.equal(parseRetryAfter(value, now), RETRY_AFTER.defaultMs, String(value));
    }
  });

  it("los límites son razonables", () => {
    assert.equal(RETRY_AFTER.minMs, 1000);
    assert.equal(RETRY_AFTER.maxMs, 300_000);
    assert.equal(RETRY_AFTER.defaultMs, 30_000);
  });
});

describe("checkIn — sin conexión", () => {
  it("timeout: offline sin reintentar", async () => {
    await withApi(() => { /* never answers */ }, async (api) => {
      const started = Date.now();
      const result = await createCheckInClient({ config: configFor(api.url, { requestTimeoutMs: 150 }) })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.deepEqual(result, { kind: "offline", reason: "timeout", errorCode: "ETIMEDOUT", attempts: 1 });
      assert.ok(Date.now() - started < 1500);
      assert.equal(api.requests.length, 1);
    });
  });

  it("timeout también cuando el servidor envía la respuesta a cuentagotas", async () => {
    await withApi((req, body, res) => {
      res.writeHead(200);
      res.write("{");
      // never ends
    }, async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url, { requestTimeoutMs: 150 }) })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.equal(result.kind, "offline");
      assert.equal(result.reason, "timeout");
    });
  });

  it("conexión rechazada: offline", async () => {
    const port = await closedPort();
    const result = await createCheckInClient({ config: configFor(`http://127.0.0.1:${port}`) })
      .checkIn({ sessionId: SESSION, qrCredentials: QR });
    assert.deepEqual(result, { kind: "offline", reason: "network", errorCode: "ECONNREFUSED", attempts: 1 });
  });

  it("falla de DNS: offline", async () => {
    const result = await createCheckInClient({
      config: configFor("https://no-existe.invalid", { requestTimeoutMs: 3000 }),
    }).checkIn({ sessionId: SESSION, qrCredentials: QR });
    assert.equal(result.kind, "offline");
  });

  it("el servidor corta la conexión a mitad de la respuesta: offline", async () => {
    await withApi((req, body, res) => {
      res.writeHead(200, { "Content-Length": "1000" });
      res.write("{");
      setImmediate(() => res.socket.destroy());
    }, async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url) })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.equal(result.kind, "offline");
      assert.equal(result.reason, "network");
    });
  });

  it("el servidor cierra sin responder: offline", async () => {
    await withApi((req) => req.socket.destroy(), async (api) => {
      const result = await createCheckInClient({ config: configFor(api.url) })
        .checkIn({ sessionId: SESSION, qrCredentials: QR });
      assert.equal(result.kind, "offline");
    });
  });

  it("un error síncrono del módulo http no se propaga", async () => {
    const httpModule = { request() { throw Object.assign(new Error("boom"), { code: "ERR_X" }); } };
    const result = await createCheckInClient({ config: configFor("https://api.example.test"), httpModule })
      .checkIn({ sessionId: SESSION, qrCredentials: QR });
    assert.deepEqual(result, { kind: "offline", reason: "network", errorCode: "ERR_X", attempts: 1 });
  });
});
