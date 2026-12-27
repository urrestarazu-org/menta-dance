"use strict";
const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

/**
 * Static checks of the systemd unit. They do NOT replace `systemd-analyze
 * verify` or a real start on the Raspberry Pi (see README): they only keep the
 * decisions that matter from being edited away by accident.
 */

const UNIT = path.join(__dirname, "..", "systemd", "menta-qr-bridge.service");
const text = fs.readFileSync(UNIT, "utf8");

/** @returns {Record<string, Record<string, string[]>>} section -> key -> values (comments and blanks skipped) */
function parseUnit(source) {
  const sections = {};
  let current = null;
  for (const raw of source.split("\n")) {
    const line = raw.trim();
    if (line === "" || line.startsWith("#") || line.startsWith(";")) continue;
    const header = /^\[(\w+)\]$/.exec(line);
    if (header) { current = header[1]; sections[current] = {}; continue; }
    const eq = line.indexOf("=");
    assert.ok(current && eq > 0, `línea inválida: ${line}`);
    const key = line.slice(0, eq);
    (sections[current][key] ||= []).push(line.slice(eq + 1));
  }
  return sections;
}

const unit = parseUnit(text);
const service = unit.Service;

describe("systemd/menta-qr-bridge.service", () => {
  it("tiene las tres secciones y sin líneas inválidas", () => {
    assert.deepEqual(Object.keys(unit), ["Unit", "Service", "Install"]);
    assert.deepEqual(unit.Install.WantedBy, ["multi-user.target"]);
  });

  it("corre con un usuario sin privilegios y los grupos input y gpio", () => {
    assert.deepEqual(service.User, ["menta-qr"]);
    assert.notEqual(service.User[0], "root");
    assert.deepEqual(service.SupplementaryGroups, ["input gpio"]);
    assert.equal(service.DynamicUser, undefined);
  });

  it("ExecStart usa rutas absolutas, node directo (sin shell) y el archivo de configuración", () => {
    const [exec] = service.ExecStart;
    const parts = exec.split(" ");
    assert.ok(path.isAbsolute(parts[0]));
    assert.ok(!/\b(sh|bash)\b/.test(parts[0]));
    assert.ok(path.isAbsolute(parts[1]) && parts[1].endsWith("bin/qr-bridge.js"));
    assert.deepEqual(parts.slice(2), ["--config", "/etc/menta-qr-reader/config.json"]);
    assert.ok(!/[;&|$`]/.test(exec));
  });

  it("reinicia ante fallos sin reintentar a toda velocidad ni repetir errores de configuración", () => {
    assert.deepEqual(service.Restart, ["on-failure"]);
    assert.ok(Number(service.RestartSec[0]) >= 5);
    assert.deepEqual(service.RestartPreventExitStatus, ["64 78"]);
    assert.ok(Number(unit.Unit.StartLimitBurst[0]) <= 10);
    assert.ok(Number(unit.Unit.StartLimitIntervalSec[0]) >= 60);
  });

  it("el tiempo de parada cubre la espera de los check-in en curso (2 x 5 s + 0,5 s + 1 s)", () => {
    assert.ok(Number(service.TimeoutStopSec[0]) >= 12);
  });

  it("registra en journald", () => {
    assert.deepEqual(service.StandardOutput, ["journal"]);
    assert.deepEqual(service.StandardError, ["journal"]);
    assert.deepEqual(service.SyslogIdentifier, ["menta-qr-bridge"]);
  });

  it("aplica el endurecimiento conservador", () => {
    for (const [key, value] of Object.entries({
      NoNewPrivileges: "yes", ProtectSystem: "strict", ProtectHome: "yes", PrivateTmp: "yes",
      ProtectKernelTunables: "yes", ProtectKernelModules: "yes", ProtectControlGroups: "yes",
      RestrictSUIDSGID: "yes", LockPersonality: "yes", RestrictNamespaces: "yes", UMask: "0077",
    })) {
      assert.deepEqual(service[key], [value], key);
    }
    assert.deepEqual(service.CapabilityBoundingSet, [""]);
  });

  it("limita los dispositivos a input y gpiochip y NO usa PrivateDevices", () => {
    assert.deepEqual(service.DevicePolicy, ["closed"]);
    assert.deepEqual(service.DeviceAllow.sort(), ["char-gpiochip rw", "char-input rw"]);
    assert.equal(service.PrivateDevices, undefined);
    assert.ok(!/^\s*PrivateDevices\s*=\s*(yes|true|1)/mi.test(text));
  });

  it("no restringe lo que Node necesita (JIT de V8) ni deja escribir el sistema", () => {
    assert.equal(service.MemoryDenyWriteExecute, undefined);
    assert.equal(service.ReadWritePaths, undefined);
  });

  it("no lleva credenciales ni variables de entorno con secretos", () => {
    assert.equal(service.Environment, undefined);
    assert.equal(service.EnvironmentFile, undefined);
    assert.ok(!/token|secret|password|bearer/i.test(text.replace(/^#.*$/gm, "")));
  });
});
