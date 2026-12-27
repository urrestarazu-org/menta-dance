"use strict";
const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const { createLogNotifier, createCompositeNotifier } = require("../src/notifier");

const OUTCOME = { category: "accepted", code: "CHECKED_IN", message: "Ingreso registrado" };

function memoryLogger() {
  const lines = [];
  const make = (level) => (event, fields = {}) => lines.push({ level, event, ...fields });
  return { lines, info: make("info"), warn: make("warn"), error: make("error") };
}

describe("createLogNotifier", () => {
  it("escribe el mensaje con el nivel de su categoría", () => {
    const logger = memoryLogger();
    const notifier = createLogNotifier(logger);
    notifier.notify(OUTCOME);
    notifier.notify({ category: "rejected", code: "X", message: "m" });
    notifier.notify({ category: "offline", code: "OFFLINE", message: "m" });
    assert.deepEqual(logger.lines.map((l) => l.level), ["info", "warn", "error"]);
  });
});

describe("createCompositeNotifier", () => {
  it("avisa a todos los notificadores en orden con el mismo resultado", () => {
    const seen = [];
    const composite = createCompositeNotifier(
      [{ notify: (o) => seen.push(["a", o]) }, { notify: (o) => seen.push(["b", o]) }],
      memoryLogger(),
    );
    composite.notify(OUTCOME);
    assert.deepEqual(seen, [["a", OUTCOME], ["b", OUTCOME]]);
  });

  it("un notificador que lanza no impide que avisen los demás ni propaga el error", () => {
    const logger = memoryLogger();
    const seen = [];
    const composite = createCompositeNotifier(
      [{ notify() { throw new TypeError("boom"); } }, { notify: (o) => seen.push(o) }],
      logger,
    );
    assert.doesNotThrow(() => composite.notify(OUTCOME));
    assert.equal(seen.length, 1);
    const failure = logger.lines.find((l) => l.event === "notifier_failed");
    assert.equal(failure.level, "error");
    assert.equal(failure.error, "TypeError");
  });

  it("un notificador que rechaza una promesa se registra y no deja un rechazo sin atender", async () => {
    const logger = memoryLogger();
    const composite = createCompositeNotifier([{ notify: () => Promise.reject(new RangeError("late")) }], logger);
    composite.notify(OUTCOME);
    await new Promise((resolve) => setImmediate(resolve));
    assert.equal(logger.lines.find((l) => l.event === "notifier_failed").error, "RangeError");
  });

  it("no espera a un notificador lento: el check-in no se demora", async () => {
    const composite = createCompositeNotifier([{ notify: () => new Promise(() => {}) }], memoryLogger());
    const result = await Promise.race([
      Promise.resolve(composite.notify(OUTCOME)),
      new Promise((resolve) => setTimeout(() => resolve("blocked"), 100)),
    ]);
    assert.notEqual(result, "blocked");
  });

  it("sin notificadores no hace nada", () => {
    assert.doesNotThrow(() => createCompositeNotifier([], memoryLogger()).notify(OUTCOME));
  });
});
