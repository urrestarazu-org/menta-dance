"use strict";
const { describe, it, afterEach, mock } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("fs");

const { deviceName, isUsbDevice, listDevices, detectGM65 } = require("../../lib/infrastructure/DeviceLocator");

afterEach(() => mock.restoreAll());

// ── deviceName ─────────────────────────────────────────────────────────────

describe("deviceName", () => {
  it("lee el nombre desde sysfs y elimina el salto de línea", () => {
    mock.method(fs, "readFileSync", () => "GM65 Scanner\n");
    assert.equal(deviceName("/dev/input/event4"), "GM65 Scanner");
  });

  it("retorna 'desconocido' cuando sysfs no existe", () => {
    mock.method(fs, "readFileSync", () => { throw Object.assign(new Error(), { code: "ENOENT" }); });
    assert.equal(deviceName("/dev/input/event4"), "desconocido");
  });

  it("usa el basename del path para construir la ruta sysfs", () => {
    let capturedPath;
    mock.method(fs, "readFileSync", (p) => { capturedPath = p; return "Dev\n"; });
    deviceName("/dev/input/event7");
    assert.ok(capturedPath.includes("event7"), `sysfs path esperado con event7, recibido: ${capturedPath}`);
  });
});

// ── isUsbDevice ────────────────────────────────────────────────────────────

describe("isUsbDevice", () => {
  it("retorna true para bustype USB (0x0003)", () => {
    mock.method(fs, "readFileSync", () => "0003\n");
    assert.equal(isUsbDevice("event4"), true);
  });

  it("retorna false para bustype PS/2 (0x0011)", () => {
    mock.method(fs, "readFileSync", () => "0011\n");
    assert.equal(isUsbDevice("event0"), false);
  });

  it("retorna false cuando sysfs falla", () => {
    mock.method(fs, "readFileSync", () => { throw new Error("ENOENT"); });
    assert.equal(isUsbDevice("event99"), false);
  });
});

// ── listDevices ────────────────────────────────────────────────────────────

describe("listDevices", () => {
  it("filtra entradas que no son event* y ordena numéricamente", () => {
    mock.method(fs, "readdirSync", () => ["event2", "mice", "event0", "event10", "js0"]);
    mock.method(fs, "readFileSync", (p) => {
      if (p.endsWith("/name"))    return "Test Device\n";
      if (p.endsWith("/bustype")) return "0003\n";
      throw new Error("ENOENT");
    });

    const devices = listDevices();
    assert.equal(devices.length, 3);
    assert.equal(devices[0].path, "/dev/input/event0");
    assert.equal(devices[1].path, "/dev/input/event2");
    assert.equal(devices[2].path, "/dev/input/event10");
  });

  it("incluye nombre y flag usb en cada entrada", () => {
    mock.method(fs, "readdirSync", () => ["event0"]);
    mock.method(fs, "readFileSync", (p) => {
      if (p.endsWith("/name"))    return "MyScanner\n";
      if (p.endsWith("/bustype")) return "0003\n";
      throw new Error();
    });

    const [dev] = listDevices();
    assert.equal(dev.name, "MyScanner");
    assert.equal(dev.usb, true);
  });

  it("retorna [] cuando /dev/input no es legible", () => {
    mock.method(fs, "readdirSync", () => { throw new Error("EACCES"); });
    assert.deepEqual(listDevices(), []);
  });
});

// ── detectGM65 ─────────────────────────────────────────────────────────────

describe("detectGM65", () => {
  it("primera pasada: encuentra dispositivo por keyword conocido", () => {
    mock.method(fs, "readdirSync", () => ["event0", "event1"]);
    mock.method(fs, "readFileSync", (p) => {
      if (p.includes("event0/device/name")) return "USB Keyboard\n";
      if (p.includes("event1/device/name")) return "GM65 Scanner\n";
      if (p.endsWith("/bustype"))           return "0003\n";
      throw new Error();
    });

    assert.equal(detectGM65(), "/dev/input/event1");
  });

  it("segunda pasada: elige USB que no está en la lista de exclusión", () => {
    mock.method(fs, "readdirSync", () => ["event0", "event1"]);
    mock.method(fs, "readFileSync", (p) => {
      if (p.includes("event0/device/name"))       return "USB Keyboard\n";
      if (p.includes("event0/device/id/bustype")) return "0003\n";
      if (p.includes("event1/device/name"))       return "USBKey Chip USBKey Module\n";
      if (p.includes("event1/device/id/bustype")) return "0003\n";
      throw new Error();
    });

    assert.equal(detectGM65(), "/dev/input/event1");
  });

  it("segunda pasada: excluye mouse USB", () => {
    mock.method(fs, "readdirSync", () => ["event0"]);
    mock.method(fs, "readFileSync", (p) => {
      if (p.endsWith("/name"))    return "USB Mouse\n";
      if (p.endsWith("/bustype")) return "0003\n";
      throw new Error();
    });

    assert.equal(detectGM65(), null);
  });

  it("retorna null cuando no hay dispositivos coincidentes", () => {
    mock.method(fs, "readdirSync", () => ["event0"]);
    mock.method(fs, "readFileSync", (p) => {
      if (p.endsWith("/name"))    return "USB Keyboard\n";
      if (p.endsWith("/bustype")) return "0003\n";
      throw new Error();
    });

    assert.equal(detectGM65(), null);
  });

  it("retorna null cuando /dev/input está vacío", () => {
    mock.method(fs, "readdirSync", () => []);
    assert.equal(detectGM65(), null);
  });
});
