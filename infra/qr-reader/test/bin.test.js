"use strict";
const { describe, it, beforeEach, afterEach } = require("node:test");
const assert = require("node:assert/strict");
const { spawn, spawnSync } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const { parseArgs, EXIT } = require("../bin/qr-bridge");

const BIN = path.join(__dirname, "..", "bin", "qr-bridge.js");
const FAKE_DEVICE_TOKEN = "fake-device-credential-for-unit-tests";
const DEVICE_ID = "33333333-3333-4333-8333-333333333333";

let dir;
beforeEach(() => { dir = fs.mkdtempSync(path.join(os.tmpdir(), "qr-bin-")); });
afterEach(() => { fs.rmSync(dir, { recursive: true, force: true }); });

function writeConfig(mode = 0o600, extra = {}) {
  const file = path.join(dir, "config.json");
  fs.writeFileSync(file, JSON.stringify({
    apiBaseUrl: "http://127.0.0.1:9",
    deviceId: DEVICE_ID,
    deviceToken: FAKE_DEVICE_TOKEN,
    // A device path that does not exist: the lib just keeps retrying, no hardware needed.
    devicePath: path.join(dir, "no-such-event-device"),
    ...extra,
  }));
  fs.chmodSync(file, mode);
  return file;
}

const run = (args, env = {}) => spawnSync(process.execPath, [BIN, ...args], {
  encoding: "utf8", env: { PATH: process.env.PATH, ...env }, timeout: 10_000,
});

describe("parseArgs", () => {
  it("sin argumentos", () => {
    assert.deepEqual(parseArgs([]), { help: false, configPath: undefined });
  });

  it("--config con ruta y --help", () => {
    assert.deepEqual(parseArgs(["--config", "/etc/x.json"]), { help: false, configPath: "/etc/x.json" });
    assert.equal(parseArgs(["-h"]).help, true);
    assert.equal(parseArgs(["--help"]).help, true);
  });

  it("rechaza --config sin valor y opciones desconocidas", () => {
    assert.throws(() => parseArgs(["--config"]), /--config requiere/);
    assert.throws(() => parseArgs(["--config", "--help"]), /--config requiere/);
    assert.throws(() => parseArgs(["--otra"]), /Opción desconocida/);
  });
});

describe("qr-bridge (proceso)", () => {
  it("--help imprime el uso y sale con 0", () => {
    const r = run(["--help"]);
    assert.equal(r.status, EXIT.OK);
    assert.match(r.stdout, /Uso: node bin\/qr-bridge\.js/);
  });

  it("una opción inválida sale con 64", () => {
    const r = run(["--nope"]);
    assert.equal(r.status, EXIT.USAGE);
    assert.match(r.stderr, /Opción desconocida/);
  });

  it("sin ruta de configuración sale con 78 y explica cómo indicarla", () => {
    const r = run([]);
    assert.equal(r.status, EXIT.CONFIG);
    assert.match(r.stderr, /QR_READER_CONFIG/);
  });

  it("un archivo con permisos abiertos sale con 78, pide chmod 600 y no imprime la credencial", () => {
    const r = run(["--config", writeConfig(0o644)]);
    assert.equal(r.status, EXIT.CONFIG);
    assert.match(r.stderr, /chmod 600/);
    assert.ok(!`${r.stdout}${r.stderr}`.includes(FAKE_DEVICE_TOKEN));
  });

  it("la ruta puede venir de QR_READER_CONFIG", () => {
    const r = run([], { QR_READER_CONFIG: writeConfig(0o640) });
    assert.equal(r.status, EXIT.CONFIG);
    assert.match(r.stderr, /chmod 600/);
  });

  it("arranca, imprime ruta y deviceId (nunca la credencial) y se apaga limpio con SIGTERM", async () => {
    const file = writeConfig();
    const child = spawn(process.execPath, [BIN, "--config", file], {
      env: { PATH: process.env.PATH }, stdio: ["ignore", "pipe", "pipe"],
    });
    let output = "";
    child.stdout.on("data", (d) => { output += d; });
    child.stderr.on("data", (d) => { output += d; });

    const exited = new Promise((resolve) => child.on("exit", (code, signal) => resolve({ code, signal })));
    const deadline = Date.now() + 5000;
    while (!output.includes("event=reader_reconnecting") && Date.now() < deadline) {
      await new Promise((resolve) => setTimeout(resolve, 20));
    }
    child.kill("SIGTERM");
    const { code, signal } = await exited;

    assert.equal(signal, null);
    assert.equal(code, 0);
    assert.match(output, /event=start/);
    assert.ok(output.includes(`config=${file}`));
    assert.ok(output.includes(`deviceId=${DEVICE_ID}`));
    assert.match(output, /event=reader_reconnecting/);
    assert.match(output, /event=shutdown/);
    assert.ok(!output.includes(FAKE_DEVICE_TOKEN));
  });
});
