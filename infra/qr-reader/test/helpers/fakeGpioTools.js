"use strict";
const fs = require("node:fs");
const path = require("node:path");

/**
 * Writes fake `gpiodetect`, `gpioset` and `timeout` executables into `dir`, so
 * a real bridge process can be tested without GPIO hardware: put `dir` first
 * on its PATH. Every call is appended to `log`; the fake `timeout` stays "on"
 * until it receives SIGTERM, then records `TERM` and exits, exactly like the
 * real wrapper would end a beep that is cut short by a shutdown.
 */
function installFakeGpioTools(dir, log) {
  const scripts = {
    gpiodetect: [
      "#!/bin/sh",
      'echo "gpiodetect" >> "$FAKE_GPIO_LOG"',
      'echo "gpiochip0 [pinctrl-bcm2712] (32 lines)"',
      'echo "gpiochip4 [pinctrl-rp1] (54 lines)"',
    ],
    gpioset: [
      "#!/bin/sh",
      'echo "gpioset $*" >> "$FAKE_GPIO_LOG"',
      'if [ "$1" = "--version" ]; then echo "gpioset (libgpiod) v2.1.2"; fi',
    ],
    timeout: [
      "#!/bin/sh",
      'echo "timeout $*" >> "$FAKE_GPIO_LOG"',
      "sleep 30 &",
      "pid=$!",
      'trap \'echo TERM >> "$FAKE_GPIO_LOG"; kill $pid 2>/dev/null; exit 143\' TERM',
      "wait $pid",
    ],
  };
  fs.mkdirSync(dir, { recursive: true });
  for (const [name, lines] of Object.entries(scripts)) {
    const file = path.join(dir, name);
    fs.writeFileSync(file, `${lines.join("\n")}\n`);
    fs.chmodSync(file, 0o755);
  }
  fs.writeFileSync(log, "");
  return { env: { FAKE_GPIO_LOG: log, PATH: `${dir}:/usr/bin:/bin` } };
}

module.exports = { installFakeGpioTools };
