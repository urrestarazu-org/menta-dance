"use strict";

/**
 * Fake command runner for the buzzer: no process is ever spawned.
 *
 * It records every call and plays the part of `gpiodetect`, `gpioset --version`
 * and the `timeout ... gpioset ...` wrapper (it "exits" with 124 after the
 * requested duration, like `timeout` does, or when `kill()` is called).
 */

const RP1_DETECT = [
  "gpiochip0 [pinctrl-bcm2712] (32 lines)",
  "gpiochip4 [pinctrl-rp1] (54 lines)",
  "",
].join("\n");

const ok = (stdout = "") => ({ code: 0, signal: null, stdout, stderr: "", error: null });

/**
 * @param {object} [options]
 * @param {string} [options.detect] stdout of gpiodetect
 * @param {string} [options.version] stdout of `gpioset --version`
 * @param {(call: object) => object|undefined} [options.override] returns a result to replace the default one
 * @param {boolean} [options.hang] a `timeout` child never exits by itself (only SIGKILL stops it)
 */
function createFakeRunner({ detect = RP1_DETECT, version = "gpioset (libgpiod) v2.1.2\n", override, hang = false } = {}) {
  const calls = [];
  let active = 0;
  let maxActive = 0;

  function run(cmd, args) {
    const call = { cmd, args: [...args], at: Date.now(), signals: [], endedAt: null };
    calls.push(call);
    const forced = override && override(call);

    if (forced) {
      return { done: Promise.resolve(forced), kill() {} };
    }
    if (cmd === "gpiodetect") return { done: Promise.resolve(ok(detect)), kill() {} };
    if (cmd === "gpioset" && args.includes("--version")) return { done: Promise.resolve(ok(version)), kill() {} };
    if (cmd !== "timeout") {
      return { done: Promise.resolve({ ...ok(), code: 127, stderr: `fake: unexpected ${cmd}` }), kill() {} };
    }

    // `timeout --signal=TERM --kill-after=1 <seconds> gpioset ...`
    const seconds = Number(args.find((arg) => /^\d+(\.\d+)?$/.test(arg)));
    active += 1;
    maxActive = Math.max(maxActive, active);
    let finish;
    const done = new Promise((resolve) => { finish = resolve; });
    const end = (result) => {
      if (call.endedAt !== null) return;
      call.endedAt = Date.now();
      active -= 1;
      clearTimeout(timer);
      finish(result);
    };
    const timer = hang ? null : setTimeout(() => end({ ...ok(), code: 124 }), seconds * 1000);
    return {
      done,
      kill(signal = "SIGTERM") {
        call.signals.push(signal);
        if (!hang || signal === "SIGKILL") end({ code: null, signal, stdout: "", stderr: "", error: null });
      },
    };
  }

  return {
    run,
    calls,
    get maxActive() { return maxActive; },
    get active() { return active; },
    beeps: () => calls.filter((call) => call.cmd === "timeout"),
  };
}

module.exports = { createFakeRunner, RP1_DETECT, ok };
