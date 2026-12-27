"use strict";
const { KEYMAP, KEY_NAMES, KC_LSHIFT, KC_RSHIFT, KC_CAPSLOCK } = require("../keymap");

class KeyState {
  constructor() {
    this._capsOn  = false;
    this._shiftOn = false;
  }

  // Call on KEY_DOWN for modifiers; CapsLock must only be called on KEY_DOWN (not KEY_HOLD)
  pressModifier(code) {
    if (code === KC_CAPSLOCK)                          this._capsOn  = !this._capsOn;
    else if (code === KC_LSHIFT || code === KC_RSHIFT) this._shiftOn = true;
  }

  releaseModifier(code) {
    if (code === KC_LSHIFT || code === KC_RSHIFT) this._shiftOn = false;
  }

  resolveChar(code) {
    const pair = KEYMAP[code];
    if (!pair) return null;
    return pair[this._capsOn !== this._shiftOn ? 1 : 0];
  }

  keyName(code) {
    return KEY_NAMES[code] || `0x${code.toString(16)}`;
  }

  reset() {
    this._capsOn  = false;
    this._shiftOn = false;
  }

  get isUpper() { return this._capsOn !== this._shiftOn; }
  get capsOn()  { return this._capsOn; }
  get shiftOn() { return this._shiftOn; }
}

module.exports = { KeyState };
