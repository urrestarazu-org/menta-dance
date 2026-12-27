"use strict";
const fs   = require("fs");
const path = require("path");

function deviceName(eventPath) {
  const ev  = path.basename(eventPath);
  const sys = `/sys/class/input/${ev}/device/name`;
  try { return fs.readFileSync(sys, "utf8").trim(); } catch { return "desconocido"; }
}

function isUsbDevice(ev) {
  const bustypePath = `/sys/class/input/${ev}/device/id/bustype`;
  try {
    const bustype = parseInt(fs.readFileSync(bustypePath, "utf8").trim(), 16);
    return bustype === 0x0003;
  } catch { return false; }
}

function listDevices() {
  try {
    return fs.readdirSync("/dev/input")
      .filter(f => f.startsWith("event"))
      .sort((a, b) => parseInt(a.replace("event", "")) - parseInt(b.replace("event", "")))
      .map(ev => ({
        path: `/dev/input/${ev}`,
        name: deviceName(`/dev/input/${ev}`),
        usb:  isUsbDevice(ev),
      }));
  } catch {
    return [];
  }
}

function detectGM65() {
  const scannerKeywords = ["gm65", "barcode", "scanner", "qr", "honeywell", "zebra", "newland"];
  const exclude         = ["keyboard", "mouse", "receiver", "semico", "trackpad", "touchpad", "power button"];

  const devices = listDevices();

  // Primera pasada: keywords conocidos de escáner
  for (const { path: p, name } of devices) {
    if (scannerKeywords.some(k => name.toLowerCase().includes(k))) return p;
  }

  // Segunda pasada: USB HID fuera de la lista de exclusión
  for (const { path: p, name, usb } of devices) {
    if (usb && !exclude.some(k => name.toLowerCase().includes(k))) return p;
  }

  return null;
}

module.exports = { deviceName, isUsbDevice, listDevices, detectGM65 };
