"use strict";
const { describe, it, afterEach } = require("node:test");
const assert = require("node:assert/strict");
const { EventEmitter } = require("events");
const { GM65Reader } = require("../lib/reader");
const { EV_KEY, KEY_DOWN, KEY_HOLD } = require("../lib/infrastructure/EventParser");
const { KC_ENTER, KC_LSHIFT, KC_RSHIFT, KC_CAPSLOCK } = require("../lib/keymap");

// ── Fake stream inyectable ────────────────────────────────────────────────

class FakeDeviceStream extends EventEmitter {
  constructor() { super(); this.started = false; this.stopped = false; }
  start() { this.started = true; }
  stop()  { this.stopped = true; this.emit("close"); }

  send(type, code, value) {
    this.emit("inputEvent", { type, code, value });
  }
  key(code, value) { this.send(EV_KEY, code, value); }
}

// Cada lector creado se detiene al terminar el test: stop() limpia el ScanBuffer
// y, con él, el timer de `bufferTimeout` (60 s) que, si no, mantiene vivo el
// proceso y alarga `npm test` a ~60 s.
const createdReaders = [];
afterEach(() => {
  while (createdReaders.length > 0) createdReaders.pop().stop();
});

function newReader(opts) {
  const reader = new GM65Reader(opts);
  createdReaders.push(reader);
  return reader;
}

function makeReader(opts = {}) {
  const stream = new FakeDeviceStream();
  const reader = newReader({ bufferTimeout: 60000, ...opts, stream });
  return { reader, stream };
}

// ── DI — delegación al stream ─────────────────────────────────────────────

describe("GM65Reader — inyección de dependencias", () => {
  it("start() delega al stream inyectado", () => {
    const { reader, stream } = makeReader();
    reader.start();
    assert.equal(stream.started, true);
  });

  it("stop() delega al stream inyectado", () => {
    const { reader, stream } = makeReader();
    reader.stop();
    assert.equal(stream.stopped, true);
  });

  it("stop() emite close", () => {
    const { reader } = makeReader();
    let closed = false;
    reader.once("close", () => { closed = true; });
    reader.stop();
    assert.equal(closed, true);
  });
});

// ── Forwarding de eventos del stream ─────────────────────────────────────

describe("GM65Reader — forwarding de eventos", () => {
  it("forwarding open", () => {
    const { reader, stream } = makeReader();
    let payload;
    reader.once("open", (ev) => { payload = ev; });
    stream.emit("open", { device: "/dev/input/event4", name: "GM65" });
    assert.deepEqual(payload, { device: "/dev/input/event4", name: "GM65" });
  });

  it("forwarding deviceError", () => {
    const { reader, stream } = makeReader();
    let received;
    reader.once("deviceError", (e) => { received = e; });
    const err = new Error("read error");
    stream.emit("deviceError", err);
    assert.equal(received, err);
  });

  it("forwarding reconnecting", () => {
    const { reader, stream } = makeReader();
    let payload;
    reader.once("reconnecting", (ev) => { payload = ev; });
    stream.emit("reconnecting", { device: null, delay: 3000 });
    assert.deepEqual(payload, { device: null, delay: 3000 });
  });

  it("forwarding error", () => {
    const { reader, stream } = makeReader();
    const err = Object.assign(new Error("EACCES"), { code: "EACCES" });
    reader.once("error", () => {}); // evita unhandledRejection
    let received;
    reader.once("error", (e) => { received = e; });
    stream.emit("error", err);
    assert.equal(received, err);
  });

  it("forwarding close desde stream", () => {
    const { reader, stream } = makeReader();
    let closed = false;
    reader.once("close", () => { closed = true; });
    stream.emit("close");
    assert.equal(closed, true);
  });
});

// ── Flujo de scan completo ────────────────────────────────────────────────

describe("GM65Reader — flujo scan end-to-end", () => {
  it("acumula chars y emite scan en ENTER", async () => {
    const { reader, stream } = makeReader();
    reader.start();

    const scanP = new Promise((res) => reader.once("scan", res));
    stream.key(30, KEY_DOWN); // a
    stream.key(48, KEY_DOWN); // b
    stream.key(46, KEY_DOWN); // c
    stream.key(KC_ENTER, KEY_DOWN);
    const scan = await scanP;

    assert.equal(scan.content, "abc");
    assert.equal(scan.length,  3);
    assert.equal(scan.index,   1);
    assert.equal(scan.hex,     Buffer.from("abc").toString("hex"));
    assert.ok(scan.timestamp);
  });

  it("LSHIFT produce mayúsculas", async () => {
    const { reader, stream } = makeReader();
    reader.start();

    const scanP = new Promise((res) => reader.once("scan", res));
    stream.key(KC_LSHIFT, KEY_DOWN);
    stream.key(30, KEY_DOWN); // A
    stream.key(KC_ENTER, KEY_DOWN);
    const scan = await scanP;
    assert.equal(scan.content, "A");
  });

  it("RSHIFT produce mayúsculas y se libera correctamente", async () => {
    const { reader, stream } = makeReader();
    reader.start();

    const scanP = new Promise((res) => reader.once("scan", res));
    stream.key(KC_RSHIFT, KEY_DOWN);
    stream.key(30, KEY_DOWN); // A
    stream.key(KC_RSHIFT, 0); // liberar shift
    stream.key(30, KEY_DOWN); // a
    stream.key(KC_ENTER, KEY_DOWN);
    const scan = await scanP;
    assert.equal(scan.content, "Aa");
  });

  it("CapsLock activa mayúsculas y se resetea tras scan", async () => {
    const { reader, stream } = makeReader();
    reader.start();
    const scans = [];
    reader.on("scan", (s) => scans.push(s));

    stream.key(KC_CAPSLOCK, KEY_DOWN);
    stream.key(30, KEY_DOWN); // A
    stream.key(KC_ENTER, KEY_DOWN);

    // Después del scan, keyState se resetea
    stream.key(30, KEY_DOWN); // a (capslock reseteado)
    stream.key(KC_ENTER, KEY_DOWN);

    await new Promise((r) => setImmediate(r));
    assert.equal(scans[0].content, "A");
    assert.equal(scans[1].content, "a");
  });

  it("KEY_HOLD en CapsLock no vuelve a activarlo", async () => {
    const { reader, stream } = makeReader();
    reader.start();

    const scanP = new Promise((res) => reader.once("scan", res));
    stream.key(KC_CAPSLOCK, KEY_DOWN); // capsOn = true
    stream.key(KC_CAPSLOCK, KEY_HOLD); // no debe togglear
    stream.key(30, KEY_DOWN);          // A
    stream.key(KC_ENTER, KEY_DOWN);
    const scan = await scanP;
    assert.equal(scan.content, "A");
  });

  it("eventos que no son EV_KEY son ignorados", () => {
    const { reader, stream } = makeReader();
    reader.start();
    let scanFired = false;
    reader.on("scan", () => { scanFired = true; });
    stream.send(0, 0, 0); // EV_SYN
    assert.equal(scanFired, false);
  });

  it("el índice incrementa con cada scan", async () => {
    const { reader, stream } = makeReader();
    reader.start();
    const indices = [];
    reader.on("scan", (s) => indices.push(s.index));

    for (let i = 0; i < 3; i++) {
      stream.key(30, KEY_DOWN);
      stream.key(KC_ENTER, KEY_DOWN);
    }
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(indices, [1, 2, 3]);
  });
});

// ── Verbose / keydown ─────────────────────────────────────────────────────

describe("GM65Reader — verbose", () => {
  it("emite keydown cuando verbose es true", async () => {
    const stream = new FakeDeviceStream();
    const reader = newReader({ verbose: true, bufferTimeout: 60000, stream });
    reader.start();

    const kp = new Promise((res) => reader.once("keydown", res));
    stream.key(30, KEY_DOWN);
    const { code, name, value } = await kp;
    assert.equal(code,  30);
    assert.equal(name,  "A");
    assert.equal(value, KEY_DOWN);
  });

  it("no emite keydown cuando verbose es false", () => {
    const { reader, stream } = makeReader({ verbose: false });
    reader.start();
    let fired = false;
    reader.on("keydown", () => { fired = true; });
    stream.key(30, KEY_DOWN);
    assert.equal(fired, false);
  });

  it("usa código hex para teclas desconocidas", async () => {
    const stream = new FakeDeviceStream();
    const reader = newReader({ verbose: true, bufferTimeout: 60000, stream });
    reader.start();

    const kp = new Promise((res) => reader.once("keydown", res));
    stream.key(999, KEY_DOWN);
    const { name } = await kp;
    assert.match(name, /^0x/);
  });
});

// ── Timeout ───────────────────────────────────────────────────────────────

describe("GM65Reader — timeout", () => {
  it("emite timeout con el contenido parcial", async () => {
    const stream = new FakeDeviceStream();
    const reader = newReader({ bufferTimeout: 40, stream });
    reader.start();

    const tp = new Promise((res) => reader.once("timeout", res));
    stream.key(30, KEY_DOWN); // 'a'
    const { partial } = await tp;
    assert.equal(partial, "a");
  });

  it("tras timeout, el siguiente scan empieza limpio", async () => {
    const stream = new FakeDeviceStream();
    const reader = newReader({ bufferTimeout: 40, stream });
    reader.start();

    await new Promise((res) => {
      reader.once("timeout", res);
      stream.key(KC_CAPSLOCK, KEY_DOWN);
      stream.key(30, KEY_DOWN); // 'A'
    });

    // El keyState debe haber sido reseteado por el timeout
    const scanP = new Promise((res) => reader.once("scan", res));
    stream.key(30, KEY_DOWN);     // 'a' (sin capslock)
    stream.key(KC_ENTER, KEY_DOWN);
    const scan = await scanP;
    assert.equal(scan.content, "a");
  });
});

// ── archInfo ──────────────────────────────────────────────────────────────

describe("GM65Reader — archInfo", () => {
  it("getter estático tiene la forma correcta", () => {
    const info = GM65Reader.archInfo;
    assert.ok(typeof info.arch        === "string");
    assert.ok(typeof info.eventSize   === "number");
    assert.ok(typeof info.offsetType  === "number");
    assert.ok(typeof info.offsetCode  === "number");
    assert.ok(typeof info.offsetValue === "number");
  });

  it("getter de instancia es igual al estático", () => {
    const { reader } = makeReader();
    assert.deepEqual(reader.archInfo, GM65Reader.archInfo);
  });
});
