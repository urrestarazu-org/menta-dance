"use strict";
const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const { KEYMAP, KEY_NAMES, KC_ENTER, KC_LSHIFT, KC_RSHIFT, KC_CAPSLOCK } = require("../lib/keymap");

describe("keymap — keycodes especiales", () => {
  it("KC_ENTER es 28",    () => assert.equal(KC_ENTER,    28));
  it("KC_LSHIFT es 42",  () => assert.equal(KC_LSHIFT,   42));
  it("KC_RSHIFT es 54",  () => assert.equal(KC_RSHIFT,   54));
  it("KC_CAPSLOCK es 58",() => assert.equal(KC_CAPSLOCK, 58));
});

describe("keymap — KEYMAP layout US", () => {
  it("cada entrada tiene exactamente dos variantes [sin_mayus, con_mayus]", () => {
    for (const [code, pair] of Object.entries(KEYMAP)) {
      assert.equal(pair.length, 2, `keycode ${code} no tiene dos variantes`);
    }
  });

  it("dígitos: sin shift → dígito, con shift → símbolo", () => {
    assert.deepEqual(KEYMAP[2],  ["1", "!"]);
    assert.deepEqual(KEYMAP[3],  ["2", "@"]);
    assert.deepEqual(KEYMAP[4],  ["3", "#"]);
    assert.deepEqual(KEYMAP[5],  ["4", "$"]);
    assert.deepEqual(KEYMAP[6],  ["5", "%"]);
    assert.deepEqual(KEYMAP[7],  ["6", "^"]);
    assert.deepEqual(KEYMAP[8],  ["7", "&"]);
    assert.deepEqual(KEYMAP[9],  ["8", "*"]);
    assert.deepEqual(KEYMAP[10], ["9", "("]);
    assert.deepEqual(KEYMAP[11], ["0", ")"]);
  });

  it("letras: sin shift → minúscula, con shift → mayúscula", () => {
    assert.deepEqual(KEYMAP[30], ["a", "A"]);  // A
    assert.deepEqual(KEYMAP[44], ["z", "Z"]);  // Z
    assert.deepEqual(KEYMAP[16], ["q", "Q"]);  // Q
    assert.deepEqual(KEYMAP[25], ["p", "P"]);  // P
  });

  it("espacio produce espacio en ambas variantes", () => {
    assert.deepEqual(KEYMAP[57], [" ", " "]);
  });

  it("símbolos de puntuación", () => {
    assert.deepEqual(KEYMAP[12], ["-",  "_"]);
    assert.deepEqual(KEYMAP[13], ["=",  "+"]);
    assert.deepEqual(KEYMAP[26], ["[",  "{"]);
    assert.deepEqual(KEYMAP[27], ["]",  "}"]);
    assert.deepEqual(KEYMAP[39], [";",  ":"]);
    assert.deepEqual(KEYMAP[40], ["'",  "\""]);
    assert.deepEqual(KEYMAP[41], ["`",  "~"]);
    assert.deepEqual(KEYMAP[43], ["\\", "|"]);
    assert.deepEqual(KEYMAP[51], [",",  "<"]);
    assert.deepEqual(KEYMAP[52], [".",  ">"]);
    assert.deepEqual(KEYMAP[53], ["/",  "?"]);
  });
});

describe("keymap — KEY_NAMES", () => {
  it("teclas especiales tienen nombre", () => {
    assert.equal(KEY_NAMES[KC_ENTER],    "ENTER");
    assert.equal(KEY_NAMES[KC_LSHIFT],   "LSHIFT");
    assert.equal(KEY_NAMES[KC_RSHIFT],   "RSHIFT");
    assert.equal(KEY_NAMES[KC_CAPSLOCK], "CAPSLOCK");
  });

  it("teclas de dígitos tienen nombre", () => {
    assert.equal(KEY_NAMES[2],  "1");
    assert.equal(KEY_NAMES[11], "0");
  });

  it("teclas de letras tienen nombre en mayúsculas", () => {
    assert.equal(KEY_NAMES[16], "Q");
    assert.equal(KEY_NAMES[30], "A");
    assert.equal(KEY_NAMES[44], "Z");
  });

  it("tecla ESC es 1", () => {
    assert.equal(KEY_NAMES[1], "ESC");
  });
});
