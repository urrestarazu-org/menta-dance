"use strict";
const os = require("os");

// struct input_event del kernel Linux
// 64-bit: tv_sec(8) + tv_usec(8) + type(2) + code(2) + value(4) = 24 bytes
// 32-bit: tv_sec(4) + tv_usec(4) + type(2) + code(2) + value(4) = 16 bytes
const is32bit      = os.arch() === "arm" || os.arch() === "ia32";
const EVENT_SIZE   = is32bit ? 16 : 24;
const OFFSET_TYPE  = is32bit ?  8 : 16;
const OFFSET_CODE  = is32bit ? 10 : 18;
const OFFSET_VALUE = is32bit ? 12 : 20;

const EV_KEY   = 1;
const KEY_DOWN = 1;
const KEY_HOLD = 2;

function parseEvent(buf) {
  return {
    type:  buf.readUInt16LE(OFFSET_TYPE),
    code:  buf.readUInt16LE(OFFSET_CODE),
    value: buf.readInt32LE(OFFSET_VALUE),
  };
}

const archInfo = Object.freeze({
  arch:        os.arch(),
  eventSize:   EVENT_SIZE,
  offsetType:  OFFSET_TYPE,
  offsetCode:  OFFSET_CODE,
  offsetValue: OFFSET_VALUE,
});

module.exports = {
  EVENT_SIZE, OFFSET_TYPE, OFFSET_CODE, OFFSET_VALUE,
  EV_KEY, KEY_DOWN, KEY_HOLD,
  parseEvent, archInfo,
};
