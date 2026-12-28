"use strict";
const { describe, it, afterEach } = require("node:test");
const assert = require("node:assert/strict");
const { ScanBuffer } = require("../../lib/domain/ScanBuffer");

// Cada buffer creado se limpia al terminar el test: clear() cancela el timer de
// `bufferTimeout` (60 s por defecto), que si no mantiene vivo el proceso y
// alarga `npm test` a ~60 s.
const createdBuffers = [];
afterEach(() => {
  while (createdBuffers.length > 0) createdBuffers.pop().clear();
});

function makeBuffer({ bufferTimeout = 60000, onScan = () => {}, onTimeout = () => {} } = {}) {
  const buffer = new ScanBuffer({ bufferTimeout, onScan, onTimeout });
  createdBuffers.push(buffer);
  return buffer;
}

// ── append ─────────────────────────────────────────────────────────────────

describe("ScanBuffer — append", () => {
  it("acumula caracteres en orden", () => {
    const buf = makeBuffer();
    buf.append("a");
    buf.append("b");
    buf.append("c");
    assert.equal(buf.size, 3);
  });
});

// ── flush ──────────────────────────────────────────────────────────────────

describe("ScanBuffer — flush", () => {
  it("llama onScan con el payload correcto", () => {
    let received;
    const buf = makeBuffer({ onScan: (s) => { received = s; } });
    buf.append("a");
    buf.append("b");
    buf.flush();

    assert.equal(received.content, "ab");
    assert.equal(received.length,  2);
    assert.equal(received.index,   1);
    assert.equal(received.hex,     Buffer.from("ab").toString("hex"));
    assert.ok(typeof received.timestamp === "string");
  });

  it("vacía el buffer tras flush", () => {
    const buf = makeBuffer({ onScan: () => {} });
    buf.append("x");
    buf.flush();
    assert.equal(buf.size, 0);
  });

  it("no llama onScan si el buffer está vacío", () => {
    let called = false;
    const buf = makeBuffer({ onScan: () => { called = true; } });
    buf.flush();
    assert.equal(called, false);
  });

  it("incrementa el índice con cada flush", () => {
    const indices = [];
    const buf = makeBuffer({ onScan: (s) => indices.push(s.index) });
    for (let i = 0; i < 3; i++) {
      buf.append("x");
      buf.flush();
    }
    assert.deepEqual(indices, [1, 2, 3]);
  });

  it("el índice se preserva entre limpiezas de buffer (stop/start)", () => {
    const indices = [];
    const buf = makeBuffer({ onScan: (s) => indices.push(s.index) });
    buf.append("x");
    buf.flush();     // index 1
    buf.clear();
    buf.append("y");
    buf.flush();     // index 2 — count no se resetea con clear()
    assert.deepEqual(indices, [1, 2]);
  });
});

// ── timeout ────────────────────────────────────────────────────────────────

describe("ScanBuffer — timeout", () => {
  it("dispara onTimeout con el contenido parcial", async () => {
    let received;
    const buf = makeBuffer({
      bufferTimeout: 30,
      onTimeout: (ev) => { received = ev; },
    });
    buf.append("x");
    await new Promise((r) => setTimeout(r, 60));
    assert.equal(received.partial, "x");
  });

  it("vacía el buffer tras timeout", async () => {
    const buf = makeBuffer({ bufferTimeout: 30, onTimeout: () => {} });
    buf.append("a");
    await new Promise((r) => setTimeout(r, 60));
    assert.equal(buf.size, 0);
  });

  it("no dispara onTimeout si el buffer está vacío al expirar", async () => {
    let called = false;
    const buf = makeBuffer({
      bufferTimeout: 30,
      onTimeout: () => { called = true; },
    });
    buf.append("a");
    buf.flush(); // vacía el buffer antes del timeout
    await new Promise((r) => setTimeout(r, 60));
    assert.equal(called, false);
  });

  it("flush antes de timeout cancela el timer", async () => {
    let timeoutFired = false;
    const buf = makeBuffer({
      bufferTimeout: 30,
      onScan:    () => {},
      onTimeout: () => { timeoutFired = true; },
    });
    buf.append("a");
    buf.flush();
    await new Promise((r) => setTimeout(r, 60));
    assert.equal(timeoutFired, false);
  });
});

// ── clear ──────────────────────────────────────────────────────────────────

describe("ScanBuffer — clear", () => {
  it("descarta el contenido pendiente", () => {
    const buf = makeBuffer();
    buf.append("a");
    buf.clear();
    assert.equal(buf.size, 0);
  });

  it("cancela el timer pendiente", async () => {
    let called = false;
    const buf = makeBuffer({
      bufferTimeout: 30,
      onTimeout: () => { called = true; },
    });
    buf.append("a");
    buf.clear();
    await new Promise((r) => setTimeout(r, 60));
    assert.equal(called, false);
  });
});
