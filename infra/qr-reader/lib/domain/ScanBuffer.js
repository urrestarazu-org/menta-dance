"use strict";

class ScanBuffer {
  constructor({ bufferTimeout, onScan, onTimeout }) {
    this._bufferTimeout = bufferTimeout;
    this._onScan        = onScan;
    this._onTimeout     = onTimeout;
    this._buffer        = "";
    this._count         = 0;
    this._timerId       = null;
  }

  append(char) {
    this._buffer += char;
    this._resetTimer();
  }

  flush() {
    clearTimeout(this._timerId);
    this._timerId = null;
    if (this._buffer.length === 0) return;
    this._count++;
    const scan = {
      index:     this._count,
      timestamp: new Date().toISOString(),
      content:   this._buffer,
      length:    this._buffer.length,
      hex:       Buffer.from(this._buffer).toString("hex"),
    };
    this._buffer = "";
    this._onScan(scan);
  }

  // Cancels any pending timer; preserves _count across stop/start cycles
  clear() {
    clearTimeout(this._timerId);
    this._timerId = null;
    this._buffer  = "";
  }

  get size() { return this._buffer.length; }

  _resetTimer() {
    clearTimeout(this._timerId);
    this._timerId = setTimeout(() => {
      if (this._buffer.length === 0) return;
      const partial = this._buffer;
      this._buffer  = "";
      this._onTimeout({ partial });
    }, this._bufferTimeout);
  }
}

module.exports = { ScanBuffer };
