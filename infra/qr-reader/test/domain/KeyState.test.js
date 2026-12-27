"use strict";
const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const { KeyState } = require("../../lib/domain/KeyState");
const { KC_LSHIFT, KC_RSHIFT, KC_CAPSLOCK } = require("../../lib/keymap");

function makeState() { return new KeyState(); }

// ── Estado inicial ─────────────────────────────────────────────────────────

describe("KeyState — estado inicial", () => {
  it("capsOn es false", ()  => assert.equal(makeState().capsOn,  false));
  it("shiftOn es false", () => assert.equal(makeState().shiftOn, false));
  it("isUpper es false", () => assert.equal(makeState().isUpper, false));
});

// ── pressModifier — Shift ──────────────────────────────────────────────────

describe("KeyState — pressModifier Shift", () => {
  it("LSHIFT activa shiftOn", () => {
    const s = makeState();
    s.pressModifier(KC_LSHIFT);
    assert.equal(s.shiftOn, true);
    assert.equal(s.isUpper, true);
  });

  it("RSHIFT activa shiftOn", () => {
    const s = makeState();
    s.pressModifier(KC_RSHIFT);
    assert.equal(s.shiftOn, true);
  });
});

// ── releaseModifier ────────────────────────────────────────────────────────

describe("KeyState — releaseModifier", () => {
  it("soltar LSHIFT desactiva shiftOn", () => {
    const s = makeState();
    s.pressModifier(KC_LSHIFT);
    s.releaseModifier(KC_LSHIFT);
    assert.equal(s.shiftOn, false);
  });

  it("soltar RSHIFT desactiva shiftOn", () => {
    const s = makeState();
    s.pressModifier(KC_RSHIFT);
    s.releaseModifier(KC_RSHIFT);
    assert.equal(s.shiftOn, false);
  });

  it("soltar tecla no-modificador no cambia estado", () => {
    const s = makeState();
    s.pressModifier(KC_LSHIFT);
    s.releaseModifier(30); // keycode 'a'
    assert.equal(s.shiftOn, true);
  });
});

// ── pressModifier — CapsLock ───────────────────────────────────────────────

describe("KeyState — pressModifier CapsLock", () => {
  it("primer press activa capsOn", () => {
    const s = makeState();
    s.pressModifier(KC_CAPSLOCK);
    assert.equal(s.capsOn, true);
  });

  it("segundo press desactiva capsOn (toggle)", () => {
    const s = makeState();
    s.pressModifier(KC_CAPSLOCK);
    s.pressModifier(KC_CAPSLOCK);
    assert.equal(s.capsOn, false);
  });

  it("CapsLock + Shift produce isUpper false (XOR)", () => {
    const s = makeState();
    s.pressModifier(KC_CAPSLOCK);
    s.pressModifier(KC_LSHIFT);
    assert.equal(s.isUpper, false);
  });
});

// ── resolveChar ────────────────────────────────────────────────────────────

describe("KeyState — resolveChar", () => {
  it("sin shift: devuelve minúscula para letra", () => {
    const s = makeState();
    assert.equal(s.resolveChar(30), "a"); // keycode 30 = a
  });

  it("con shift: devuelve mayúscula para letra", () => {
    const s = makeState();
    s.pressModifier(KC_LSHIFT);
    assert.equal(s.resolveChar(30), "A");
  });

  it("con CapsLock: devuelve mayúscula para letra", () => {
    const s = makeState();
    s.pressModifier(KC_CAPSLOCK);
    assert.equal(s.resolveChar(30), "A");
  });

  it("CapsLock + Shift = minúscula (XOR)", () => {
    const s = makeState();
    s.pressModifier(KC_CAPSLOCK);
    s.pressModifier(KC_LSHIFT);
    assert.equal(s.resolveChar(30), "a");
  });

  it("shift + dígito produce símbolo", () => {
    const s = makeState();
    s.pressModifier(KC_LSHIFT);
    assert.equal(s.resolveChar(2), "!"); // keycode 2 = '1' / '!'
  });

  it("keycode sin mapeo devuelve null", () => {
    const s = makeState();
    assert.equal(s.resolveChar(999), null);
  });
});

// ── keyName ────────────────────────────────────────────────────────────────

describe("KeyState — keyName", () => {
  it("devuelve nombre para tecla conocida", () => {
    assert.equal(makeState().keyName(KC_LSHIFT), "LSHIFT");
    assert.equal(makeState().keyName(30), "A");
  });

  it("devuelve '0x...' para tecla desconocida", () => {
    assert.match(makeState().keyName(999), /^0x/);
  });
});

// ── reset ──────────────────────────────────────────────────────────────────

describe("KeyState — reset", () => {
  it("limpia capsOn y shiftOn", () => {
    const s = makeState();
    s.pressModifier(KC_CAPSLOCK);
    s.pressModifier(KC_LSHIFT);
    s.reset();
    assert.equal(s.capsOn,  false);
    assert.equal(s.shiftOn, false);
  });

  it("tras reset, resolveChar devuelve minúscula", () => {
    const s = makeState();
    s.pressModifier(KC_CAPSLOCK);
    s.reset();
    assert.equal(s.resolveChar(30), "a");
  });
});
