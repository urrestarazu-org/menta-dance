"use strict";
const fs = require("fs");
const { EventEmitter } = require("events");
const { deviceName, detectGM65 } = require("./DeviceLocator");
const { EVENT_SIZE, parseEvent } = require("./EventParser");

/**
 * Abre un dispositivo /dev/input/eventX, lee en loop y emite inputEvent por cada
 * struct input_event completo recibido. Gestiona reconexión automática.
 *
 * Eventos emitidos:
 *   open         { device, name }
 *   inputEvent   { type, code, value }
 *   deviceError  Error                  — error de lectura temporal (precede a reconnecting)
 *   reconnecting { device, delay }
 *   error        Error                  — error fatal (EACCES)
 *   close                               — stop() llamado
 */
class DeviceStream extends EventEmitter {
  constructor({ device = null, reconnectDelay = 3000 } = {}) {
    super();
    this._device        = device;
    this._reconnectDelay = reconnectDelay;
    this._fd            = null;
    this._buf           = Buffer.alloc(EVENT_SIZE);
    this._running       = false;
    this._reconnectId   = null;
  }

  start() {
    if (this._running) return;
    this._running = true;
    this._openDevice();
  }

  stop() {
    this._running = false;
    clearTimeout(this._reconnectId);
    if (this._fd !== null) {
      try { fs.closeSync(this._fd); } catch {}
      this._fd = null;
    }
    this.emit("close");
  }

  _openDevice() {
    if (!this._running) return;

    const devicePath = this._device || detectGM65();

    if (!devicePath) {
      this.emit("reconnecting", { device: null, delay: this._reconnectDelay });
      this._reconnectId = setTimeout(() => this._openDevice(), this._reconnectDelay);
      return;
    }

    try {
      this._fd = fs.openSync(devicePath, "r");
      this.emit("open", { device: devicePath, name: deviceName(devicePath) });
      this._readLoop();
    } catch (e) {
      if (e.code === "EACCES") {
        this.emit("error", e);
      } else {
        this.emit("deviceError", e);
        this._scheduleReconnect(devicePath);
      }
    }
  }

  _scheduleReconnect(device) {
    if (!this._running) return;
    this.emit("reconnecting", { device, delay: this._reconnectDelay });
    this._reconnectId = setTimeout(() => this._openDevice(), this._reconnectDelay);
  }

  _readLoop() {
    const loop = () => {
      if (!this._running || this._fd === null) return;

      fs.read(this._fd, this._buf, 0, EVENT_SIZE, null, (readErr, bytesRead) => {
        if (!this._running) return;

        if (readErr) {
          try { fs.closeSync(this._fd); } catch {}
          this._fd = null;
          this.emit("deviceError", readErr);
          this._scheduleReconnect(this._device);
          return;
        }

        if (bytesRead === 0) {
          // EOF — evitar busy-wait
          setTimeout(loop, 50);
          return;
        }

        if (bytesRead < EVENT_SIZE) {
          setImmediate(loop);
          return;
        }

        this.emit("inputEvent", parseEvent(this._buf));
        setImmediate(loop);
      });
    };
    loop();
  }
}

module.exports = { DeviceStream };
