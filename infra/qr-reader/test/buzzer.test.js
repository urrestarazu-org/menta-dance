"use strict";
const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const { createBuzzer, createProcessRunner, parseChips, parseMajorVersion, BuzzerSetupError } = require("../src/buzzer");
const { createFakeRunner } = require("./helpers/fakeGpio");

// Short patterns keep the suite fast; the real defaults live in config.js.
const FAST = { accepted: [30], rejected: [30, 20, 30, 20, 30], offline: [80] };

function memoryLogger() {
  const lines = [];
  const make = (level) => (event, fields = {}) => lines.push({ level, event, ...fields });
  return { lines, info: make("info"), warn: make("warn"), error: make("error") };
}

function build(options = {}) {
  const runner = options.runner || createFakeRunner();
  const logger = options.logger || memoryLogger();
  const buzzer = createBuzzer({
    config: { line: 17, chip: null, activeHigh: true, patterns: FAST, ...options.config },
    runner,
    logger,
    killGraceMs: 40,
    ...options.extra,
  });
  return { buzzer, runner, logger };
}

const waitFor = async (predicate, ms = 2000) => {
  const deadline = Date.now() + ms;
  while (!predicate() && Date.now() < deadline) await new Promise((r) => setTimeout(r, 5));
  assert.ok(predicate(), "condición no alcanzada a tiempo");
};

describe("parseChips / parseMajorVersion", () => {
  it("lee el nombre y la etiqueta de cada chip de la salida de gpiodetect", () => {
    const chips = parseChips("gpiochip0 [pinctrl-bcm2712] (32 lines)\ngpiochip4 [pinctrl-rp1] (54 lines)\n");
    assert.deepEqual(chips, [
      { name: "gpiochip0", label: "pinctrl-bcm2712" },
      { name: "gpiochip4", label: "pinctrl-rp1" },
    ]);
  });

  it("ignora líneas que no son un chip", () => {
    assert.deepEqual(parseChips("basura\n\ngpiochip1 [x] (8 lines)\n"), [{ name: "gpiochip1", label: "x" }]);
    assert.deepEqual(parseChips(""), []);
  });

  it("lee la versión mayor de libgpiod", () => {
    assert.equal(parseMajorVersion("gpioset (libgpiod) v1.6.3\nCopyright"), 1);
    assert.equal(parseMajorVersion("gpioset (libgpiod) v2.1.2"), 2);
    assert.equal(parseMajorVersion("gpioset (libgpiod) 2.2"), 2);
    assert.equal(parseMajorVersion("???"), null);
  });
});

describe("createBuzzer — validación de argumentos", () => {
  const make = (config) => () => createBuzzer({ config: { patterns: FAST, ...config }, runner: createFakeRunner() });

  it("exige una línea entera entre 0 y 27 (nunca llega texto al proceso)", () => {
    assert.throws(make({ line: "17; reboot" }), /line/);
    assert.throws(make({ line: -1 }), /line/);
    assert.throws(make({ line: 28 }), /line/);
    assert.throws(make({ line: 1.5 }), /line/);
    assert.throws(make({}), /line/);
  });

  it("exige que el chip tenga la forma gpiochipN", () => {
    assert.throws(make({ line: 4, chip: "gpiochip0; ls" }), /chip/);
    assert.throws(make({ line: 4, chip: "-c" }), /chip/);
  });

  it("exige un runner", () => {
    assert.throws(() => createBuzzer({ config: { line: 4, patterns: FAST } }), /runner/);
  });
});

describe("createBuzzer — comandos", () => {
  it("detecta el chip del header por la etiqueta pinctrl-rp1 (sin número fijo) y la versión de libgpiod", async () => {
    const { buzzer, runner, logger } = build();
    assert.equal(await buzzer.init(), true);
    assert.deepEqual(runner.calls.map((c) => c.cmd), ["gpiodetect", "gpioset"]);
    assert.deepEqual(runner.calls[1].args, ["--version"]);
    const ready = logger.lines.find((l) => l.event === "buzzer_ready");
    assert.equal(ready.chip, "gpiochip4");
    assert.equal(ready.libgpiod, 2);
    await buzzer.close();
  });

  it("si el kernel numera el chip RP1 como gpiochip0 usa ese", async () => {
    const runner = createFakeRunner({ detect: "gpiochip0 [pinctrl-rp1] (54 lines)\ngpiochip10 [pinctrl-bcm2712] (32 lines)\n" });
    const { buzzer } = build({ runner });
    buzzer.play("accepted");
    await buzzer.idle();
    assert.ok(runner.beeps()[0].args.includes("gpiochip0"));
    await buzzer.close();
  });

  it("con un chip configurado no ejecuta gpiodetect", async () => {
    const { buzzer, runner } = build({ config: { chip: "gpiochip7" } });
    await buzzer.init();
    assert.ok(!runner.calls.some((c) => c.cmd === "gpiodetect"));
    buzzer.play("accepted");
    await buzzer.idle();
    assert.ok(runner.beeps()[0].args.includes("gpiochip7"));
    await buzzer.close();
  });

  it("libgpiod v2: timeout acota el sonido y gpioset usa --chip", async () => {
    const { buzzer, runner } = build();
    buzzer.play("accepted");
    await buzzer.idle();
    assert.deepEqual(runner.beeps()[0].args, [
      "--signal=TERM", "--kill-after=1", "0.030", "gpioset", "--chip", "gpiochip4", "17=1",
    ]);
    await buzzer.close();
  });

  it("libgpiod v1 (Bookworm): gpioset --mode=signal con el chip como argumento", async () => {
    const runner = createFakeRunner({ version: "gpioset (libgpiod) v1.6.3\n" });
    const { buzzer } = build({ runner });
    buzzer.play("accepted");
    await buzzer.idle();
    assert.deepEqual(runner.beeps()[0].args, [
      "--signal=TERM", "--kill-after=1", "0.030", "gpioset", "--mode=signal", "gpiochip4", "17=1",
    ]);
    await buzzer.close();
  });

  it("activeHigh=false enciende con 0", async () => {
    const { buzzer, runner } = build({ config: { activeHigh: false } });
    buzzer.play("accepted");
    await buzzer.idle();
    assert.equal(runner.beeps()[0].args.at(-1), "17=0");
    await buzzer.close();
  });

  it("cada categoría hace sonar su patrón: 1, 3 y 1 pitidos con las duraciones configuradas", async () => {
    const { buzzer, runner } = build();
    for (const [category, expected] of [["accepted", ["0.030"]], ["rejected", ["0.030", "0.030", "0.030"]], ["offline", ["0.080"]]]) {
      runner.calls.length = 0;
      buzzer.play(category);
      await buzzer.idle();
      assert.deepEqual(runner.beeps().map((c) => c.args[2]), expected, category);
    }
    await buzzer.close();
  });

  it("respeta el silencio entre pitidos", async () => {
    const { buzzer, runner } = build();
    buzzer.play("rejected");
    await buzzer.idle();
    const [a, b] = runner.beeps();
    assert.ok(b.at - a.endedAt >= 15, `silencio de ${b.at - a.endedAt} ms`);
    await buzzer.close();
  });

  it("una categoría desconocida no suena", async () => {
    const { buzzer, runner } = build();
    assert.equal(buzzer.play("otra"), false);
    await buzzer.idle();
    assert.equal(runner.beeps().length, 0);
    await buzzer.close();
  });
});

describe("createBuzzer — cola", () => {
  it("encola los patrones en orden y nunca superpone dos pitidos", async () => {
    const { buzzer, runner } = build();
    buzzer.play("accepted");
    buzzer.play("rejected");
    buzzer.play("offline");
    await buzzer.idle();
    assert.deepEqual(runner.beeps().map((c) => c.args[2]), ["0.030", "0.030", "0.030", "0.030", "0.080"]);
    assert.equal(runner.maxActive, 1);
    await buzzer.close();
  });

  it("notify devuelve enseguida: no espera a que termine el sonido ni bloquea el event loop", async () => {
    const { buzzer } = build({ config: { patterns: { accepted: [300], rejected: [300], offline: [300] } } });
    await buzzer.init();
    let ticks = 0;
    const interval = setInterval(() => { ticks += 1; }, 5);
    const started = Date.now();
    const result = buzzer.notify({ category: "accepted", code: "CHECKED_IN", message: "x" });
    assert.ok(Date.now() - started < 50);
    assert.ok(!(result instanceof Promise) || (await Promise.race([result, new Promise((r) => setTimeout(() => r("slow"), 100))])) !== "slow");
    await buzzer.idle();
    clearInterval(interval);
    assert.ok(ticks >= 20, `el event loop siguió girando (${ticks} ticks)`);
    await buzzer.close();
  });

  it("acota la cola: una ráfaga descarta lo que sobra y avisa una sola vez", async () => {
    const { buzzer, runner, logger } = build({ extra: { maxQueue: 2 } });
    const accepted = [];
    for (let i = 0; i < 10; i += 1) accepted.push(buzzer.play("accepted"));
    await buzzer.idle();
    // 1 en curso + 2 en cola (el primero puede aún no haber salido de la cola al llamar al segundo)
    assert.ok(runner.beeps().length <= 3, `sonaron ${runner.beeps().length}`);
    assert.ok(runner.beeps().length >= 2);
    assert.ok(accepted.includes(false));
    assert.equal(logger.lines.filter((l) => l.event === "buzzer_queue_full").length, 1);
    await buzzer.close();
  });

  it("avisa de nuevo si la cola se vuelve a llenar después de vaciarse", async () => {
    const { buzzer, logger } = build({ extra: { maxQueue: 1 } });
    for (let round = 0; round < 2; round += 1) {
      for (let i = 0; i < 6; i += 1) buzzer.play("accepted");
      await buzzer.idle();
    }
    assert.equal(logger.lines.filter((l) => l.event === "buzzer_queue_full").length, 2);
    await buzzer.close();
  });
});

describe("createBuzzer — fallos (nunca rompen ni demoran el check-in)", () => {
  it("sin gpiodetect: avisa una vez con la pista en español y los avisos siguientes no hacen nada", async () => {
    const runner = createFakeRunner({
      override: (call) => (call.cmd === "gpiodetect" ? { code: null, signal: null, stdout: "", stderr: "", error: { code: "ENOENT" } } : undefined),
    });
    const { buzzer, logger } = build({ runner });
    assert.equal(buzzer.notify({ category: "accepted" }), undefined);
    await buzzer.idle();
    buzzer.play("accepted");
    buzzer.play("rejected");
    await buzzer.idle();
    const warnings = logger.lines.filter((l) => l.event === "buzzer_unavailable");
    assert.equal(warnings.length, 1);
    assert.equal(warnings[0].level, "warn");
    assert.match(warnings[0].hint, /apt install gpiod/);
    assert.match(warnings[0].hint, /usermod -aG gpio/);
    assert.equal(runner.beeps().length, 0);
    assert.equal(runner.calls.filter((c) => c.cmd === "gpiodetect").length, 1);
    await buzzer.close();
  });

  it("sin chip pinctrl-rp1 ni chip configurado: avisa y pide configurar buzzer.chip", async () => {
    const runner = createFakeRunner({ detect: "gpiochip0 [pinctrl-bcm2711] (58 lines)\n" });
    const { buzzer, logger } = build({ runner });
    assert.equal(await buzzer.init(), false);
    const warning = logger.lines.find((l) => l.event === "buzzer_unavailable");
    assert.match(warning.hint, /buzzer\.chip/);
    await buzzer.close();
  });

  it("gpioset ausente (no se puede leer la versión): avisa y no suena", async () => {
    const runner = createFakeRunner({
      override: (call) => (call.cmd === "gpioset" ? { code: null, signal: null, stdout: "", stderr: "", error: { code: "ENOENT" } } : undefined),
    });
    const { buzzer, logger } = build({ runner });
    assert.equal(await buzzer.init(), false);
    assert.match(logger.lines.find((l) => l.event === "buzzer_unavailable").hint, /apt install gpiod/);
    await buzzer.close();
  });

  it("versión de libgpiod ilegible: avisa", async () => {
    const { buzzer, logger } = build({ runner: createFakeRunner({ version: "???" }) });
    assert.equal(await buzzer.init(), false);
    assert.ok(logger.lines.some((l) => l.event === "buzzer_unavailable"));
    await buzzer.close();
  });

  it("permiso denegado al sonar: avisa una sola vez (grupo gpio) y la cola sigue avanzando", async () => {
    const runner = createFakeRunner({
      override: (call) => (call.cmd === "timeout"
        ? { code: 1, signal: null, stdout: "", stderr: "gpioset: unable to request lines: Permission denied", error: null }
        : undefined),
    });
    const { buzzer, logger } = build({ runner });
    buzzer.play("rejected");
    buzzer.play("accepted");
    buzzer.play("accepted");
    await buzzer.idle();
    const errors = logger.lines.filter((l) => l.event === "buzzer_error");
    assert.equal(errors.length, 1);
    assert.match(errors[0].hint, /grupo gpio/);
    // The first failure aborts its pattern (1 try), then one try per queued pattern.
    assert.equal(runner.beeps().length, 3);
    await buzzer.close();
  });

  it("vuelve a avisar si el fallo reaparece después de un sonido correcto", async () => {
    let failNext = true;
    const runner = createFakeRunner({
      override: (call) => {
        if (call.cmd !== "timeout" || !failNext) return undefined;
        return { code: 1, signal: null, stdout: "", stderr: "boom", error: null };
      },
    });
    const { buzzer, logger } = build({ runner });
    buzzer.play("accepted");
    await buzzer.idle();
    failNext = false;
    buzzer.play("accepted");
    await buzzer.idle();
    failNext = true;
    buzzer.play("accepted");
    await buzzer.idle();
    assert.equal(logger.lines.filter((l) => l.event === "buzzer_error").length, 2);
    await buzzer.close();
  });

  it("un chip que no existe sugiere revisar gpiodetect", async () => {
    const runner = createFakeRunner({
      override: (call) => (call.cmd === "timeout"
        ? { code: 1, signal: null, stdout: "", stderr: "gpioset: cannot find GPIO chip character device 'gpiochip9'", error: null }
        : undefined),
    });
    const { buzzer, logger } = build({ runner, config: { chip: "gpiochip9" } });
    buzzer.play("accepted");
    await buzzer.idle();
    assert.match(logger.lines.find((l) => l.event === "buzzer_error").hint, /gpiodetect/);
    await buzzer.close();
  });

  it("un logger que lanza no rompe nada", async () => {
    const throwing = { info() { throw new Error("x"); }, warn() { throw new Error("x"); }, error() { throw new Error("x"); } };
    const runner = createFakeRunner({ detect: "" });
    const { buzzer } = build({ runner, logger: throwing });
    assert.doesNotThrow(() => buzzer.play("accepted"));
    await buzzer.idle();
    await buzzer.close();
  });

  it("un proceso que ignora a timeout se corta con SIGKILL pasado el margen", async () => {
    const runner = createFakeRunner({ hang: true });
    const { buzzer } = build({ runner });
    buzzer.play("accepted");
    await waitFor(() => runner.beeps().length === 1);
    await buzzer.idle();
    assert.deepEqual(runner.beeps()[0].signals, ["SIGKILL"]);
    await buzzer.close();
  });
});

describe("createBuzzer — apagado", () => {
  it("close() termina el pitido en curso, descarta la cola y deja el pin libre", async () => {
    const { buzzer, runner } = build({ config: { patterns: { accepted: [2000], rejected: [2000], offline: [2000] } } });
    buzzer.play("accepted");
    buzzer.play("rejected");
    await waitFor(() => runner.beeps().length === 1);
    const started = Date.now();
    await buzzer.close();
    assert.ok(Date.now() - started < 500, "close no espera a que termine el pitido");
    assert.deepEqual(runner.beeps()[0].signals, ["SIGTERM"]);
    assert.equal(runner.active, 0);
    await new Promise((r) => setTimeout(r, 50));
    assert.equal(runner.beeps().length, 1, "la cola descartada no suena");
  });

  it("close() durante un silencio entre pitidos corta el patrón", async () => {
    const { buzzer, runner } = build({ config: { patterns: { accepted: [30], rejected: [30, 1000, 30], offline: [30] } } });
    buzzer.play("rejected");
    await waitFor(() => runner.beeps().length === 1 && runner.active === 0);
    await buzzer.close();
    await new Promise((r) => setTimeout(r, 80));
    assert.equal(runner.beeps().length, 1);
  });

  it("close() escala a SIGKILL si el proceso ignora SIGTERM", async () => {
    const runner = createFakeRunner({ hang: true });
    const { buzzer } = build({ runner, config: { patterns: { accepted: [2000], rejected: [2000], offline: [2000] } } });
    buzzer.play("accepted");
    await waitFor(() => runner.beeps().length === 1);
    await buzzer.close();
    assert.deepEqual(runner.beeps()[0].signals, ["SIGTERM", "SIGKILL"]);
  });

  it("después de close() no suena nada y close() es idempotente", async () => {
    const { buzzer, runner } = build();
    await buzzer.close();
    await buzzer.close();
    assert.equal(buzzer.play("accepted"), false);
    await buzzer.idle();
    assert.equal(runner.calls.length, 0);
  });

  it("close() sin haber usado nunca el zumbador no ejecuta nada", async () => {
    const { buzzer, runner } = build();
    await buzzer.close();
    assert.equal(runner.calls.length, 0);
  });
});

describe("createProcessRunner (procesos reales, sin hardware)", () => {
  const runner = createProcessRunner();

  it("captura stdout y el código de salida", async () => {
    const result = await runner.run(process.execPath, ["-e", "process.stdout.write('hola'); process.exit(3)"]).done;
    assert.equal(result.stdout, "hola");
    assert.equal(result.code, 3);
    assert.equal(result.error, null);
  });

  it("pasa los argumentos tal cual, sin shell", async () => {
    const hostile = "a; echo pwned $(id) `id`";
    const result = await runner.run(process.execPath, ["-e", "process.stdout.write(process.argv[1])", hostile]).done;
    assert.equal(result.stdout, hostile);
  });

  it("un comando inexistente no lanza: devuelve el error en el resultado", async () => {
    const result = await runner.run("no-such-binary-for-qr-tests", []).done;
    assert.equal(result.error.code, "ENOENT");
  });

  it("kill() termina el proceso", async () => {
    const handle = runner.run(process.execPath, ["-e", "setInterval(() => {}, 1000)"]);
    setTimeout(() => handle.kill("SIGTERM"), 100);
    const result = await handle.done;
    assert.equal(result.signal, "SIGTERM");
  });

  it("acota lo que guarda de stdout/stderr", async () => {
    const result = await runner.run(process.execPath, ["-e", "process.stdout.write('x'.repeat(100000))"]).done;
    assert.ok(result.stdout.length <= 8192);
  });
});

describe("BuzzerSetupError", () => {
  it("lleva una pista en español", () => {
    const e = new BuzzerSetupError("motivo", "pista");
    assert.equal(e.hint, "pista");
    assert.equal(e.name, "BuzzerSetupError");
  });
});
