"use strict";
const { EventEmitter } = require("events");
const { KeyState }     = require("./domain/KeyState");
const { ScanBuffer }   = require("./domain/ScanBuffer");
const { DeviceStream } = require("./infrastructure/DeviceStream");
const { archInfo, EV_KEY, KEY_DOWN, KEY_HOLD } = require("./infrastructure/EventParser");
const { KC_ENTER, KC_LSHIFT, KC_RSHIFT, KC_CAPSLOCK } = require("./keymap");

/**
 * Orquestador del lector GM65.
 *
 * Acepta un `stream` inyectado (útil en tests); si se omite crea un DeviceStream.
 *
 * Eventos emitidos:
 *   open         { device, name }
 *   scan         { index, timestamp, content, length, hex }
 *   timeout      { partial }
 *   reconnecting { device, delay }
 *   deviceError  Error
 *   keydown      { code, name, value }   — solo con verbose: true
 *   close
 *   error        Error                   — fatal
 */
class GM65Reader extends EventEmitter {
  constructor({
    device = null,
    verbose = false,
    bufferTimeout = 2000,
    reconnectDelay = 3000,
    stream = null,
  } = {}) {
    super();
    this.verbose       = verbose;
    this.bufferTimeout = bufferTimeout;

    this._keyState = new KeyState();
    this._scanBuf  = new ScanBuffer({
      bufferTimeout,
      onScan:    (scan) => { this._keyState.reset(); this.emit("scan", scan); },
      onTimeout: (ev)   => { this._keyState.reset(); this.emit("timeout", ev); },
    });

    this._stream = stream || new DeviceStream({ device, reconnectDelay });
    this._wireStream();
  }

  start() {
    this._stream.start();
  }

  stop() {
    this._stream.stop();   // emits "close", forwarded by _wireStream
    this._scanBuf.clear();
  }

  static get archInfo() { return archInfo; }
  get archInfo()         { return archInfo; }

  _wireStream() {
    const s = this._stream;
    s.on("open",         (ev) => this.emit("open", ev));
    s.on("error",        (e)  => this.emit("error", e));
    s.on("deviceError",  (e)  => this.emit("deviceError", e));
    s.on("reconnecting", (ev) => this.emit("reconnecting", ev));
    s.on("close",        ()   => this.emit("close"));
    s.on("inputEvent",   (ev) => this._handleInputEvent(ev));
  }

  _handleInputEvent({ type, code, value }) {
    if (type !== EV_KEY) return;

    const isDown       = value === KEY_DOWN;
    const isDownOrHold = value === KEY_DOWN || value === KEY_HOLD;

    if (isDownOrHold) {
      if (this.verbose) {
        this.emit("keydown", { code, name: this._keyState.keyName(code), value });
      }

      if (code === KC_CAPSLOCK) {
        // CapsLock solo toglea en KEY_DOWN, no en KEY_HOLD
        if (isDown) this._keyState.pressModifier(code);
      } else if (code === KC_LSHIFT || code === KC_RSHIFT) {
        this._keyState.pressModifier(code);
      } else if (code === KC_ENTER) {
        this._scanBuf.flush();
      } else {
        const char = this._keyState.resolveChar(code);
        if (char !== null) this._scanBuf.append(char);
      }
    }

    if (value === 0) {
      this._keyState.releaseModifier(code);
    }
  }
}

module.exports = { GM65Reader };
