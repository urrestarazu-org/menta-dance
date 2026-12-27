"use strict";
const { spawn } = require("node:child_process");
const { BUZZER_DEFAULTS } = require("./config");

/**
 * GPIO buzzer for the door (ADR-0050, decision 7), driven through libgpiod's
 * command line tools. No npm dependency and no native module.
 *
 * Each sound is ONE short-lived process:
 *
 *   timeout --signal=TERM --kill-after=1 <seconds> gpioset --chip <chip> <line>=<value>      (libgpiod v2)
 *   timeout --signal=TERM --kill-after=1 <seconds> gpioset --mode=signal <chip> <line>=<value> (libgpiod v1)
 *
 * `gpioset` holds the line only while it runs (the kernel releases the line
 * when the process exits), so the pin is driven exactly as long as the process
 * lives. `timeout` bounds that life even if this program is killed with
 * SIGKILL while a beep is on: the wrapper and `gpioset` are separate processes
 * and keep running until the timer expires, then the line is released.
 *
 * The chip is never hardcoded: on a Raspberry Pi 5 the 40-pin header belongs
 * to the RP1 chip (label `pinctrl-rp1`), whose number changed between kernels
 * (gpiochip4, later gpiochip0), so it is found by label with `gpiodetect`.
 *
 * Failure policy: the buzzer is a courtesy, never a dependency of the check-in.
 * `play`/`notify` never throw and never wait for the sound; a missing tool,
 * permission error or bad chip is logged (once per failure streak, with a
 * Spanish hint) and the bridge keeps running.
 */

const RP1_LABEL = "pinctrl-rp1";
const KILL_AFTER_MS = 1000; // keep in sync with --kill-after=1
const DEFAULT_MAX_QUEUE = 8;
const DEFAULT_KILL_GRACE_MS = 1000;
const MAX_CAPTURED_BYTES = 8192;
const CHIP_NAME = /^gpiochip\d{1,3}$/;

const INSTALL_HINT =
  "instalá gpiod (sudo apt install gpiod) y agregá el usuario al grupo gpio "
  + "(sudo usermod -aG gpio <usuario>); el ingreso se registra igual, solo falta el sonido";

class BuzzerSetupError extends Error {
  /**
   * @param {string} message technical reason (English, goes to the log)
   * @param {string} hint what the operator should do (Spanish)
   */
  constructor(message, hint) {
    super(message);
    this.name = "BuzzerSetupError";
    this.hint = hint;
  }
}

/** @returns {Array<{name: string, label: string}>} chips listed by `gpiodetect` */
function parseChips(text) {
  const chips = [];
  for (const line of String(text).split("\n")) {
    const match = /^(gpiochip\d+)\s+\[([^\]]*)\]/.exec(line.trim());
    if (match) chips.push({ name: match[1], label: match[2] });
  }
  return chips;
}

/** @returns {number|null} the major version in `gpioset (libgpiod) v1.6.3` */
function parseMajorVersion(text) {
  const match = /(?:libgpiod\)?\s+v?|\bv)(\d+)\.\d+/.exec(String(text));
  return match ? Number(match[1]) : null;
}

/**
 * Real runner: spawns the command with an argument vector (never a shell) and
 * resolves, never rejects, with `{code, signal, stdout, stderr, error}`.
 * @returns {{run: (cmd: string, args: string[]) => {done: Promise<object>, kill: (signal?: string) => void}}}
 */
function createProcessRunner() {
  function run(cmd, args) {
    let child;
    const done = new Promise((resolve) => {
      let stdout = "";
      let stderr = "";
      let settled = false;
      const settle = (result) => {
        if (settled) return;
        settled = true;
        resolve({ code: null, signal: null, stdout, stderr, error: null, ...result });
      };
      const append = (current, chunk) => (current.length >= MAX_CAPTURED_BYTES
        ? current
        : (current + chunk).slice(0, MAX_CAPTURED_BYTES));
      try {
        child = spawn(cmd, args, { stdio: ["ignore", "pipe", "pipe"], shell: false });
      } catch (e) {
        settle({ error: { code: e && e.code ? e.code : "SPAWN_FAILED" } });
        return;
      }
      child.stdout.setEncoding("utf8");
      child.stderr.setEncoding("utf8");
      child.stdout.on("data", (chunk) => { stdout = append(stdout, chunk); });
      child.stderr.on("data", (chunk) => { stderr = append(stderr, chunk); });
      child.on("error", (e) => settle({ error: { code: e && e.code ? e.code : "SPAWN_FAILED" } }));
      child.on("close", (code, signal) => settle({ code, signal }));
    });
    return {
      done,
      kill(signal = "SIGTERM") {
        try { if (child) child.kill(signal); } catch { /* already gone */ }
      },
    };
  }
  return { run };
}

const seconds = (ms) => (ms / 1000).toFixed(3);

function describeFailure(result) {
  const stderr = String(result.stderr || "").trim().slice(0, 200);
  const code = result.error && result.error.code;
  if (code === "ENOENT") {
    return { reason: "command_not_found", hint: INSTALL_HINT, detail: stderr };
  }
  if (code === "EACCES" || /permission denied|operation not permitted/i.test(stderr)) {
    return {
      reason: "permission_denied",
      hint: "el usuario del servicio no puede abrir /dev/gpiochip*: agregalo al grupo gpio "
        + "(sudo usermod -aG gpio <usuario>) y reiniciá el servicio",
      detail: stderr,
    };
  }
  if (/cannot find|no such (file|device)|unable to open chip/i.test(stderr)) {
    return {
      reason: "chip_not_found",
      hint: "el chip GPIO no existe: revisá la salida de gpiodetect y, si hace falta, fijalo con buzzer.chip",
      detail: stderr,
    };
  }
  return {
    reason: "gpioset_failed",
    hint: "revisá que el pin no esté en uso por otro programa y que buzzer.line sea el GPIO correcto",
    detail: stderr || (result.signal ? `signal ${result.signal}` : `exit ${result.code}`),
  };
}

/**
 * @param {object} options
 * @param {{line: number, chip?: string|null, activeHigh?: boolean, patterns?: object}} options.config
 * @param {{run: Function}} options.runner command runner (inject a fake in tests)
 * @param {{info?: Function, warn?: Function}} [options.logger]
 * @param {number} [options.maxQueue] patterns that may wait behind the one playing
 * @param {number} [options.killGraceMs] extra time before forcing a stuck process down
 */
function createBuzzer({
  config, runner, logger = {}, maxQueue = DEFAULT_MAX_QUEUE, killGraceMs = DEFAULT_KILL_GRACE_MS,
}) {
  if (!config || !Number.isInteger(config.line) || config.line < 0 || config.line > 27) {
    throw new TypeError("buzzer: config.line debe ser un entero entre 0 y 27 (número BCM)");
  }
  if (config.chip !== undefined && config.chip !== null && !CHIP_NAME.test(config.chip)) {
    throw new TypeError("buzzer: config.chip debe tener la forma gpiochipN");
  }
  if (!runner || typeof runner.run !== "function") {
    throw new TypeError("buzzer: falta el runner de comandos");
  }

  const line = config.line;
  const onValue = config.activeHigh === false ? 0 : 1;
  const patterns = { ...BUZZER_DEFAULTS.patterns, ...(config.patterns || {}) };

  const pending = [];
  let draining = null; // promise of the running drain loop
  let ready = null; // memoized init promise
  let setup = null; // {chip, major} once ready
  let unavailable = false;
  let closed = false;
  let active = null; // {handle, ...} of the sound in progress
  let sleeper = null; // {timer, resolve} of the silence in progress
  let failureLogged = false;
  let overflowLogged = false;

  function log(level, event, fields) {
    try {
      const fn = logger[level];
      if (typeof fn === "function") fn(event, fields);
    } catch { /* logging must never break the buzzer */ }
  }

  async function execute(cmd, args) {
    try {
      return await runner.run(cmd, args).done;
    } catch (e) {
      return { code: null, signal: null, stdout: "", stderr: "", error: { code: (e && e.code) || "RUNNER_FAILED" } };
    }
  }

  async function detectChip() {
    if (config.chip) return config.chip;
    const result = await execute("gpiodetect", []);
    if (result.error || result.code !== 0) {
      throw new BuzzerSetupError(`gpiodetect failed (${describeFailure(result).reason})`, INSTALL_HINT);
    }
    const chip = parseChips(result.stdout).find((c) => c.label === RP1_LABEL);
    if (!chip) {
      throw new BuzzerSetupError(
        `no GPIO chip labelled ${RP1_LABEL}`,
        "no se encontró el chip GPIO del header de la Raspberry Pi 5 (pinctrl-rp1): "
          + "fijá el chip a mano con buzzer.chip (mirá la salida de gpiodetect)",
      );
    }
    return chip.name;
  }

  async function detectMajor() {
    const result = await execute("gpioset", ["--version"]);
    if (result.error || result.code !== 0) {
      throw new BuzzerSetupError(`gpioset --version failed (${describeFailure(result).reason})`, INSTALL_HINT);
    }
    const major = parseMajorVersion(`${result.stdout}\n${result.stderr}`);
    if (major === null) {
      throw new BuzzerSetupError("could not read the libgpiod version", INSTALL_HINT);
    }
    return major;
  }

  /** Resolves true when the buzzer can sound; false (after one warning) when it cannot. */
  function init() {
    if (!ready) {
      ready = (async () => {
        if (closed) return false;
        try {
          const chip = await detectChip();
          const major = await detectMajor();
          setup = { chip, major };
          log("info", "buzzer_ready", { chip, line, libgpiod: major });
          return true;
        } catch (e) {
          unavailable = true;
          if (e instanceof BuzzerSetupError) {
            log("warn", "buzzer_unavailable", { reason: e.message, hint: e.hint });
          } else {
            log("warn", "buzzer_unavailable", { reason: e && e.name, hint: INSTALL_HINT });
          }
          return false;
        }
      })();
    }
    return ready;
  }

  function soundArgs(ms) {
    const gpioset = setup.major >= 2
      ? ["gpioset", "--chip", setup.chip, `${line}=${onValue}`]
      : ["gpioset", "--mode=signal", setup.chip, `${line}=${onValue}`];
    return ["--signal=TERM", `--kill-after=${KILL_AFTER_MS / 1000}`, seconds(ms), ...gpioset];
  }

  /** One sound of `ms` milliseconds. Resolves true when it sounded (or was cut by shutdown). */
  async function sound(ms) {
    const handle = runner.run("timeout", soundArgs(ms));
    const entry = { handle, forced: false };
    active = entry;
    const backstop = setTimeout(() => {
      entry.forced = true;
      try { handle.kill("SIGKILL"); } catch { /* ignore */ }
    }, ms + KILL_AFTER_MS + killGraceMs);
    let result;
    try {
      result = await handle.done;
    } catch (e) {
      result = { code: null, signal: null, stdout: "", stderr: "", error: { code: (e && e.code) || "RUNNER_FAILED" } };
    } finally {
      clearTimeout(backstop);
      if (active === entry) active = null;
    }
    if (closed) return true;
    // 124 is `timeout`'s "the time ran out": that is the normal end of a sound.
    const finished = !result.error && (result.code === 124 || result.code === 0 || entry.forced);
    if (finished) {
      failureLogged = false;
      return true;
    }
    if (!failureLogged) {
      failureLogged = true;
      const failure = describeFailure(result);
      log("warn", "buzzer_error", { reason: failure.reason, detail: failure.detail, hint: failure.hint });
    }
    return false;
  }

  function silence(ms) {
    return new Promise((resolve) => {
      const timer = setTimeout(() => { sleeper = null; resolve(); }, ms);
      sleeper = { timer, resolve };
    });
  }

  async function playPattern(steps) {
    for (let i = 0; i < steps.length && !closed; i += 1) {
      if (i % 2 === 0) {
        if (!await sound(steps[i])) return; // a failed sound aborts the rest of this pattern
      } else {
        await silence(steps[i]);
      }
    }
  }

  async function drain() {
    try {
      if (!await init()) {
        pending.length = 0;
        return;
      }
      while (pending.length > 0 && !closed) {
        await playPattern(patterns[pending.shift()]);
      }
      overflowLogged = false;
    } catch (e) {
      log("warn", "buzzer_error", { reason: e && e.name });
    } finally {
      // Cleared in the same turn the loop ends, so a play() can never be stranded in the queue.
      draining = null;
    }
  }

  /**
   * Queues the pattern of `category`. Never throws and never waits for the sound.
   * @returns {boolean} false when it was dropped (unknown category, full queue, closed or unavailable)
   */
  function play(category) {
    if (closed || unavailable || !Object.hasOwn(patterns, category)) return false;
    if (pending.length >= maxQueue) {
      if (!overflowLogged) {
        overflowLogged = true;
        log("warn", "buzzer_queue_full", { max: maxQueue, hint: "demasiados escaneos seguidos: se descartan avisos sonoros" });
      }
      return false;
    }
    pending.push(category);
    if (!draining) {
      draining = drain();
    }
    return true;
  }

  /** Notifier interface of the bridge (see notifier.js): fire and forget. */
  function notify(outcome) {
    play(outcome && outcome.category);
  }

  /** Resolves when nothing is playing and nothing is queued. */
  async function idle() {
    while (draining) await draining;
  }

  /**
   * Stops the sound in progress (SIGTERM, then SIGKILL after the grace time),
   * drops the queue and refuses new patterns. The pin ends released (off).
   */
  async function close() {
    if (closed) return;
    closed = true;
    pending.length = 0;
    if (sleeper) {
      clearTimeout(sleeper.timer);
      sleeper.resolve();
      sleeper = null;
    }
    const entry = active;
    if (entry) {
      try { entry.handle.kill("SIGTERM"); } catch { /* ignore */ }
      let escalation;
      const forced = new Promise((resolve) => {
        escalation = setTimeout(() => {
          try { entry.handle.kill("SIGKILL"); } catch { /* ignore */ }
          resolve();
        }, killGraceMs);
      });
      await Promise.race([entry.handle.done.catch(() => {}), forced]);
      clearTimeout(escalation);
      // After the escalation, give the SIGKILL one more grace period to be reaped.
      await Promise.race([entry.handle.done.catch(() => {}), new Promise((resolve) => setTimeout(resolve, killGraceMs).unref())]);
    }
    await idle();
  }

  return { play, notify, init, idle, close };
}

module.exports = {
  createBuzzer, createProcessRunner, parseChips, parseMajorVersion, BuzzerSetupError, RP1_LABEL,
};
