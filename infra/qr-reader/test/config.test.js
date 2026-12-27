"use strict";
const { describe, it, beforeEach, afterEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const util = require("node:util");
const {
  loadConfig, ConfigError, createRedactor, REDACTED, DEFAULTS,
} = require("../src/config");

// Valor obviamente falso: ninguna credencial real.
const FAKE_DEVICE_TOKEN = "fake-device-credential-for-unit-tests";
const FAKE_DEVICE_ID = "33333333-3333-4333-8333-333333333333";

let dir;
beforeEach(() => { dir = fs.mkdtempSync(path.join(os.tmpdir(), "qr-config-")); });
afterEach(() => { fs.rmSync(dir, { recursive: true, force: true }); });

function writeConfig(content, mode = 0o600, name = "config.json") {
  const file = path.join(dir, name);
  fs.writeFileSync(file, typeof content === "string" ? content : JSON.stringify(content));
  fs.chmodSync(file, mode);
  return file;
}

const valid = (overrides = {}) => ({
  apiBaseUrl: "https://api.example.test",
  deviceId: FAKE_DEVICE_ID,
  deviceToken: FAKE_DEVICE_TOKEN,
  ...overrides,
});

function errorOf(fn) {
  try { fn(); } catch (e) { return e; }
  assert.fail("se esperaba un error");
}

describe("loadConfig — archivo válido", () => {
  it("carga un archivo 0600 con los tres campos obligatorios y aplica los defaults", () => {
    const config = loadConfig(writeConfig(valid()));
    assert.equal(config.apiBaseUrl, "https://api.example.test");
    assert.equal(config.deviceId, FAKE_DEVICE_ID);
    assert.equal(config.deviceToken, FAKE_DEVICE_TOKEN);
    assert.equal(config.requestTimeoutMs, DEFAULTS.requestTimeoutMs);
    assert.equal(config.requestTimeoutMs, 5000);
    assert.equal(config.duplicateWindowMs, 2000);
    assert.equal(config.devicePath, null);
  });

  it("acepta los campos opcionales", () => {
    const config = loadConfig(writeConfig(valid({
      requestTimeoutMs: 1234, conflictRetryDelayMs: 50, duplicateWindowMs: 10,
      devicePath: "/dev/input/event4",
    })));
    assert.equal(config.requestTimeoutMs, 1234);
    assert.equal(config.conflictRetryDelayMs, 50);
    assert.equal(config.duplicateWindowMs, 10);
    assert.equal(config.devicePath, "/dev/input/event4");
  });

  it("normaliza la barra final de apiBaseUrl", () => {
    const config = loadConfig(writeConfig(valid({ apiBaseUrl: "https://api.example.test/" })));
    assert.equal(config.apiBaseUrl, "https://api.example.test");
  });

  it("conserva un prefijo de ruta en apiBaseUrl", () => {
    const config = loadConfig(writeConfig(valid({ apiBaseUrl: "https://example.test/menta/" })));
    assert.equal(config.apiBaseUrl, "https://example.test/menta");
  });

  it("toma la ruta de la variable QR_READER_CONFIG cuando no se pasa un argumento", () => {
    const file = writeConfig(valid());
    const config = loadConfig(undefined, { QR_READER_CONFIG: file });
    assert.equal(config.deviceId, FAKE_DEVICE_ID);
    assert.equal(config.path, file);
  });

  it("el argumento explícito gana sobre QR_READER_CONFIG", () => {
    const explicit = writeConfig(valid({ deviceId: "44444444-4444-4444-8444-444444444444" }), 0o600, "a.json");
    const other = writeConfig(valid(), 0o600, "b.json");
    const config = loadConfig(explicit, { QR_READER_CONFIG: other });
    assert.equal(config.deviceId, "44444444-4444-4444-8444-444444444444");
  });

  it("sin argumento ni variable falla indicando cómo indicar la ruta", () => {
    const e = errorOf(() => loadConfig(undefined, {}));
    assert.ok(e instanceof ConfigError);
    assert.match(e.message, /QR_READER_CONFIG/);
  });
});

describe("loadConfig — permisos", () => {
  for (const mode of [0o644, 0o640, 0o660, 0o604, 0o666, 0o777]) {
    it(`rechaza un archivo con modo ${mode.toString(8)} y pide chmod 600`, () => {
      const file = writeConfig(valid(), mode);
      const e = errorOf(() => loadConfig(file));
      assert.ok(e instanceof ConfigError);
      assert.match(e.message, /chmod 600/);
      assert.ok(e.message.includes(file));
      assert.ok(!e.message.includes(FAKE_DEVICE_TOKEN));
    });
  }

  it("acepta 0400 (solo lectura del dueño)", () => {
    const config = loadConfig(writeConfig(valid(), 0o400));
    assert.equal(config.deviceId, FAKE_DEVICE_ID);
  });

  it("rechaza una ruta que no existe", () => {
    const e = errorOf(() => loadConfig(path.join(dir, "no-existe.json")));
    assert.ok(e instanceof ConfigError);
    assert.match(e.message, /no existe|no se pudo leer/i);
  });

  it("rechaza un directorio", () => {
    const e = errorOf(() => loadConfig(dir));
    assert.ok(e instanceof ConfigError);
    assert.match(e.message, /archivo/);
  });
});

describe("loadConfig — contenido inválido", () => {
  for (const field of ["apiBaseUrl", "deviceId", "deviceToken"]) {
    it(`rechaza si falta ${field}`, () => {
      const body = valid();
      delete body[field];
      const e = errorOf(() => loadConfig(writeConfig(body)));
      assert.ok(e instanceof ConfigError);
      assert.ok(e.message.includes(field));
      assert.ok(!e.message.includes(FAKE_DEVICE_TOKEN));
    });

    it(`rechaza si ${field} está vacío o en blanco`, () => {
      for (const value of ["", "   "]) {
        const e = errorOf(() => loadConfig(writeConfig(valid({ [field]: value }))));
        assert.ok(e.message.includes(field));
      }
    });

    it(`rechaza si ${field} no es un string`, () => {
      const e = errorOf(() => loadConfig(writeConfig(valid({ [field]: 42 }))));
      assert.ok(e.message.includes(field));
    });
  }

  it("rechaza un JSON ilegible sin reproducir su contenido", () => {
    const e = errorOf(() => loadConfig(writeConfig(`{"deviceToken": "${FAKE_DEVICE_TOKEN}" oops`)));
    assert.ok(e instanceof ConfigError);
    assert.match(e.message, /JSON/);
    assert.ok(!e.message.includes(FAKE_DEVICE_TOKEN));
    assert.equal(e.cause, undefined);
  });

  it("rechaza un JSON que no es un objeto", () => {
    for (const body of ["[]", "null", '"texto"', "42"]) {
      const e = errorOf(() => loadConfig(writeConfig(body)));
      assert.ok(e instanceof ConfigError);
    }
  });

  it("rechaza claves desconocidas (evita typos silenciosos)", () => {
    const e = errorOf(() => loadConfig(writeConfig(valid({ deviceTokn: "x" }))));
    assert.match(e.message, /deviceTokn/);
  });

  for (const key of ["requestTimeoutMs", "conflictRetryDelayMs", "duplicateWindowMs"]) {
    it(`rechaza ${key} negativo, no entero o no numérico`, () => {
      for (const value of [-1, 1.5, "10", null, 10_000_000]) {
        const e = errorOf(() => loadConfig(writeConfig(valid({ [key]: value }))));
        assert.ok(e.message.includes(key), `${key}=${String(value)}`);
      }
    });
  }

  it("rechaza requestTimeoutMs en cero", () => {
    const e = errorOf(() => loadConfig(writeConfig(valid({ requestTimeoutMs: 0 }))));
    assert.match(e.message, /requestTimeoutMs/);
  });

  it("rechaza un devicePath que no sea string no vacío", () => {
    const e = errorOf(() => loadConfig(writeConfig(valid({ devicePath: "" }))));
    assert.match(e.message, /devicePath/);
  });
});

describe("loadConfig — apiBaseUrl", () => {
  it("rechaza http para un host que no es loopback", () => {
    const e = errorOf(() => loadConfig(writeConfig(valid({ apiBaseUrl: "http://api.example.test" }))));
    assert.ok(e instanceof ConfigError);
    assert.match(e.message, /https/);
  });

  for (const host of ["127.0.0.1:8081", "localhost:8081", "[::1]:8081"]) {
    it(`acepta http para el loopback ${host}`, () => {
      const config = loadConfig(writeConfig(valid({ apiBaseUrl: `http://${host}` })));
      assert.equal(config.apiBaseUrl, `http://${host}`);
    });
  }

  it("rechaza un host que parece loopback pero no lo es", () => {
    for (const url of ["http://localhost.evil.test", "http://127.0.0.1.evil.test", "http://127.0.0.2"]) {
      const e = errorOf(() => loadConfig(writeConfig(valid({ apiBaseUrl: url }))));
      assert.match(e.message, /https/, url);
    }
  });

  it("rechaza esquemas que no son http(s) y URLs mal formadas", () => {
    for (const url of ["ftp://api.example.test", "api.example.test", "https://", "javascript:alert(1)"]) {
      const e = errorOf(() => loadConfig(writeConfig(valid({ apiBaseUrl: url }))));
      assert.ok(e instanceof ConfigError, url);
    }
  });

  it("rechaza credenciales, query o fragmento embebidos en la URL", () => {
    for (const url of ["https://user:pw@api.example.test", "https://api.example.test?x=1", "https://api.example.test#x"]) {
      const e = errorOf(() => loadConfig(writeConfig(valid({ apiBaseUrl: url }))));
      assert.ok(e instanceof ConfigError, url);
      assert.ok(!e.message.includes("pw@"), url);
    }
  });
});

describe("la credencial del dispositivo no se filtra", () => {
  it("no aparece en JSON.stringify", () => {
    const config = loadConfig(writeConfig(valid()));
    const json = JSON.stringify(config);
    assert.ok(!json.includes(FAKE_DEVICE_TOKEN));
    assert.ok(json.includes(REDACTED));
    assert.ok(json.includes(FAKE_DEVICE_ID));
  });

  it("no aparece en util.inspect (ni con showHidden)", () => {
    const config = loadConfig(writeConfig(valid()));
    for (const options of [{}, { showHidden: true, depth: 5 }]) {
      assert.ok(!util.inspect(config, options).includes(FAKE_DEVICE_TOKEN));
    }
  });

  it("no aparece en String(), en plantillas ni en console.log", () => {
    const config = loadConfig(writeConfig(valid()));
    assert.ok(!String(config).includes(FAKE_DEVICE_TOKEN));
    assert.ok(!`${config}`.includes(FAKE_DEVICE_TOKEN));
    assert.ok(!util.format("%s %o %j", config, config, config).includes(FAKE_DEVICE_TOKEN));
  });

  it("no se copia con spread ni con Object.assign / Object.entries", () => {
    const config = loadConfig(writeConfig(valid()));
    assert.ok(!JSON.stringify({ ...config }).includes(FAKE_DEVICE_TOKEN));
    assert.ok(!JSON.stringify(Object.assign({}, config)).includes(FAKE_DEVICE_TOKEN));
    assert.ok(!JSON.stringify(Object.entries(config)).includes(FAKE_DEVICE_TOKEN));
    assert.ok(!Object.keys(config).includes("deviceToken"));
  });

  it("la configuración es inmutable", () => {
    const config = loadConfig(writeConfig(valid()));
    assert.throws(() => { config.deviceToken = "otro"; }, TypeError);
    assert.throws(() => { config.deviceId = "otro"; }, TypeError);
    assert.equal(config.deviceToken, FAKE_DEVICE_TOKEN);
  });

  it("ningún mensaje de error contiene la credencial", () => {
    const cases = [
      () => loadConfig(writeConfig(valid(), 0o644)),
      () => loadConfig(writeConfig(valid({ apiBaseUrl: "http://api.example.test" }))),
      () => loadConfig(writeConfig(valid({ requestTimeoutMs: -5 }))),
      () => loadConfig(writeConfig(valid({ extra: 1 }))),
      () => loadConfig(writeConfig(`${JSON.stringify(valid())} basura`)),
    ];
    for (const run of cases) {
      const e = errorOf(run);
      assert.ok(e instanceof ConfigError);
      assert.ok(!e.message.includes(FAKE_DEVICE_TOKEN));
      assert.ok(!String(e.stack).includes(FAKE_DEVICE_TOKEN));
    }
  });
});

describe("createRedactor", () => {
  it("reemplaza todas las apariciones de cada secreto", () => {
    const redact = createRedactor(["abc-secret-1", "xyz-secret-2"]);
    assert.equal(
      redact("a abc-secret-1 b abc-secret-1 c xyz-secret-2"),
      `a ${REDACTED} b ${REDACTED} c ${REDACTED}`,
    );
  });

  it("escapa caracteres especiales de expresiones regulares", () => {
    const redact = createRedactor(["a.b*c+(d)"]);
    assert.equal(redact("x a.b*c+(d) y aXb"), `x ${REDACTED} y aXb`);
  });

  it("ignora secretos vacíos o no string y deja pasar textos sin secreto", () => {
    const redact = createRedactor(["", null, undefined, 5]);
    assert.equal(redact("texto"), "texto");
  });

  it("convierte valores que no son string", () => {
    const redact = createRedactor(["s3"]);
    assert.equal(redact(12), "12");
    assert.equal(redact(null), "null");
  });

  it("la configuración ofrece su propio redactor", () => {
    const config = loadConfig(writeConfig(valid()));
    assert.equal(config.redact(`token=${FAKE_DEVICE_TOKEN}`), `token=${REDACTED}`);
  });
});
