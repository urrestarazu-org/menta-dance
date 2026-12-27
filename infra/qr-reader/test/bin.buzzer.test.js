"use strict";
const { describe, it, beforeEach, afterEach } = require("node:test");
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const { startFakeApi } = require("./helpers/fakeApi");
const { encodeScan } = require("./helpers/evdev");
const { installFakeGpioTools } = require("./helpers/fakeGpioTools");

const BIN = path.join(__dirname, "..", "bin", "qr-bridge.js");
const FAKE_DEVICE_TOKEN = "fake-device-credential-for-unit-tests";
const DEVICE_ID = "33333333-3333-4333-8333-333333333333";
const QR = "qr:11111111-1111-4111-8111-111111111111:22222222-2222-4222-8222-222222222222:jti-1:1893456000";

let dir;
let api;
let children = [];
beforeEach(async () => {
  dir = fs.mkdtempSync(path.join(os.tmpdir(), "qr-bin-buzzer-"));
  api = await startFakeApi((req, body, res) => {
    res.writeHead(201, { "Content-Type": "application/json" });
    res.end("{}");
  });
});
afterEach(async () => {
  // A failed assertion must never leave a bridge running (it would keep the test runner alive).
  for (const child of children) child.kill("SIGKILL");
  children = [];
  await api.close();
  fs.rmSync(dir, { recursive: true, force: true });
});

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function waitFor(predicate, what, ms = 8000) {
  const deadline = Date.now() + ms;
  while (!predicate() && Date.now() < deadline) await sleep(20);
  assert.ok(predicate(), `no ocurrió a tiempo: ${what}`);
}

/** Starts the bridge on a regular file that plays the part of /dev/input/eventX. */
function startBridge({ buzzer, env }) {
  const events = path.join(dir, "event-stream");
  fs.writeFileSync(events, "");
  const config = path.join(dir, "config.json");
  fs.writeFileSync(config, JSON.stringify({
    apiBaseUrl: api.url, deviceId: DEVICE_ID, deviceToken: FAKE_DEVICE_TOKEN, devicePath: events,
    ...(buzzer ? { buzzer } : {}),
  }));
  fs.chmodSync(config, 0o600);
  const child = spawn(process.execPath, [BIN, "--config", config], {
    env, stdio: ["ignore", "pipe", "pipe"],
  });
  children.push(child);
  const state = { output: "" };
  child.stdout.on("data", (d) => { state.output += d; });
  child.stderr.on("data", (d) => { state.output += d; });
  state.exited = new Promise((resolve) => child.on("exit", (code, signal) => resolve({ code, signal })));
  state.scan = (text) => fs.appendFileSync(events, encodeScan(text));
  state.stop = () => child.kill("SIGTERM");
  return state;
}

describe("qr-bridge con zumbador (herramientas GPIO falsas en el PATH)", () => {
  it("sin buzzer.enabled no ejecuta ninguna herramienta GPIO", async () => {
    const log = path.join(dir, "gpio.log");
    const { env } = installFakeGpioTools(path.join(dir, "bin"), log);
    const bridge = startBridge({ env });
    await waitFor(() => bridge.output.includes("event=reader_open"), "lector abierto");
    bridge.scan(QR);
    await waitFor(() => bridge.output.includes("category=accepted"), "ingreso aceptado");
    bridge.stop();
    assert.equal((await bridge.exited).code, 0);
    assert.equal(fs.readFileSync(log, "utf8"), "");
    assert.ok(!bridge.output.includes("buzzer_"));
  });

  it("con buzzer.enabled detecta el chip RP1, hace sonar el patrón aceptado y lo apaga al recibir SIGTERM", async () => {
    const log = path.join(dir, "gpio.log");
    const { env } = installFakeGpioTools(path.join(dir, "bin"), log);
    const bridge = startBridge({ env, buzzer: { enabled: true, line: 17 } });
    await waitFor(() => bridge.output.includes("event=buzzer_ready"), "zumbador listo");
    assert.match(bridge.output, /event=buzzer_ready chip=gpiochip4 line=17 libgpiod=2/);

    await waitFor(() => bridge.output.includes("event=reader_open"), "lector abierto");
    bridge.scan(QR);
    await waitFor(() => /timeout .*gpioset/.test(fs.readFileSync(log, "utf8")), "pitido iniciado");
    assert.match(
      fs.readFileSync(log, "utf8"),
      /timeout --signal=TERM --kill-after=1 0\.150 gpioset --chip gpiochip4 17=1/,
    );
    assert.match(bridge.output, /event=check_in .*category=accepted/);

    // The beep is still "on" (the fake never ends by itself): shutdown must cut it.
    bridge.stop();
    const { code, signal } = await bridge.exited;
    assert.equal(signal, null);
    assert.equal(code, 0);
    assert.match(fs.readFileSync(log, "utf8"), /^TERM$/m);
    assert.match(bridge.output, /event=shutdown/);
    assert.ok(!bridge.output.includes(FAKE_DEVICE_TOKEN));
  });

  it("si faltan las herramientas GPIO avisa con la pista y el check-in funciona igual", async () => {
    const empty = path.join(dir, "empty");
    fs.mkdirSync(empty);
    const bridge = startBridge({ env: { PATH: empty }, buzzer: { enabled: true, line: 17 } });
    await waitFor(() => bridge.output.includes("event=buzzer_unavailable"), "aviso del zumbador");
    assert.match(bridge.output, /level=warn event=buzzer_unavailable/);
    assert.match(bridge.output, /apt install gpiod/);

    await waitFor(() => bridge.output.includes("event=reader_open"), "lector abierto");
    bridge.scan(QR);
    await waitFor(() => bridge.output.includes("category=accepted"), "ingreso aceptado");
    assert.equal(api.requests.length, 1);
    bridge.stop();
    assert.equal((await bridge.exited).code, 0);
  });
});
