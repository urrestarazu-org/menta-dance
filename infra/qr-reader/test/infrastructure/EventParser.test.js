"use strict";
const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const os = require("os");
const {
  EVENT_SIZE, OFFSET_TYPE, OFFSET_CODE, OFFSET_VALUE,
  EV_KEY, KEY_DOWN, KEY_HOLD,
  parseEvent, archInfo,
} = require("../../lib/infrastructure/EventParser");

// ── Constantes ─────────────────────────────────────────────────────────────

describe("EventParser — constantes", () => {
  it("EVENT_SIZE es 16 (32-bit) o 24 (64-bit)", () => {
    assert.ok(EVENT_SIZE === 16 || EVENT_SIZE === 24);
  });

  it("EV_KEY es 1", ()   => assert.equal(EV_KEY,   1));
  it("KEY_DOWN es 1", () => assert.equal(KEY_DOWN, 1));
  it("KEY_HOLD es 2", () => assert.equal(KEY_HOLD, 2));

  it("offsets son coherentes con EVENT_SIZE", () => {
    assert.ok(OFFSET_TYPE  < EVENT_SIZE);
    assert.ok(OFFSET_CODE  < EVENT_SIZE);
    assert.ok(OFFSET_VALUE < EVENT_SIZE);
    assert.ok(OFFSET_VALUE + 4 <= EVENT_SIZE);
  });
});

// ── parseEvent ─────────────────────────────────────────────────────────────

describe("EventParser — parseEvent", () => {
  function makeRaw(type, code, value) {
    const buf = Buffer.alloc(EVENT_SIZE);
    buf.writeUInt16LE(type,  OFFSET_TYPE);
    buf.writeUInt16LE(code,  OFFSET_CODE);
    buf.writeInt32LE(value,  OFFSET_VALUE);
    return buf;
  }

  it("extrae type, code y value correctamente", () => {
    const ev = parseEvent(makeRaw(EV_KEY, 30, KEY_DOWN));
    assert.equal(ev.type,  EV_KEY);
    assert.equal(ev.code,  30);
    assert.equal(ev.value, KEY_DOWN);
  });

  it("admite value 0 (KEY_UP)", () => {
    const ev = parseEvent(makeRaw(EV_KEY, 42, 0));
    assert.equal(ev.value, 0);
  });

  it("admite value negativo (int32 con signo)", () => {
    const ev = parseEvent(makeRaw(EV_KEY, 1, -1));
    assert.equal(ev.value, -1);
  });

  it("type 0 (EV_SYN) se parsea sin error", () => {
    const ev = parseEvent(makeRaw(0, 0, 0));
    assert.equal(ev.type, 0);
  });
});

// ── archInfo ───────────────────────────────────────────────────────────────

describe("EventParser — archInfo", () => {
  it("archInfo.arch coincide con os.arch()", () => {
    assert.equal(archInfo.arch, os.arch());
  });

  it("archInfo.eventSize coincide con EVENT_SIZE exportado", () => {
    assert.equal(archInfo.eventSize, EVENT_SIZE);
  });

  it("archInfo tiene offsetType, offsetCode, offsetValue", () => {
    assert.equal(archInfo.offsetType,  OFFSET_TYPE);
    assert.equal(archInfo.offsetCode,  OFFSET_CODE);
    assert.equal(archInfo.offsetValue, OFFSET_VALUE);
  });

  it("archInfo está frozen (inmutable)", () => {
    assert.ok(Object.isFrozen(archInfo));
  });
});
