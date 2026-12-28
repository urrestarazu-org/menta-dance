"use strict";
const { EVENT_SIZE, OFFSET_TYPE, OFFSET_CODE, OFFSET_VALUE, EV_KEY } = require("../../lib/infrastructure/EventParser");
const { KEYMAP, KC_ENTER, KC_LSHIFT } = require("../../lib/keymap");

/**
 * Encodes the text a GM65 in HID mode "types" (US layout, Enter at the end)
 * as the raw `struct input_event` bytes of an evdev stream, so a regular file
 * can stand in for /dev/input/eventX in process-level tests.
 */

function event(code, value) {
  const buf = Buffer.alloc(EVENT_SIZE);
  buf.writeUInt16LE(EV_KEY, OFFSET_TYPE);
  buf.writeUInt16LE(code, OFFSET_CODE);
  buf.writeInt32LE(value, OFFSET_VALUE);
  return buf;
}

function lookup(char) {
  for (const [code, [plain, shifted]] of Object.entries(KEYMAP)) {
    if (plain === char) return { code: Number(code), shift: false };
    if (shifted === char) return { code: Number(code), shift: true };
  }
  throw new Error(`sin tecla para ${JSON.stringify(char)}`);
}

function encodeScan(text) {
  const events = [];
  for (const char of text) {
    const { code, shift } = lookup(char);
    if (shift) events.push(event(KC_LSHIFT, 1));
    events.push(event(code, 1), event(code, 0));
    if (shift) events.push(event(KC_LSHIFT, 0));
  }
  events.push(event(KC_ENTER, 1), event(KC_ENTER, 0));
  return Buffer.concat(events);
}

module.exports = { encodeScan };
