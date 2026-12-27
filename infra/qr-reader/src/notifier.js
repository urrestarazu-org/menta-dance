"use strict";

/**
 * Notifier interface: `notify(outcome)` where outcome is the result of
 * `outcome.toOutcome` (`{category, code, message}`, category one of
 * accepted | rejected | offline). It may return a promise.
 *
 * PR 3 plugs a GPIO buzzer implementing the same interface (one pattern per
 * category). Until then the bridge only writes the Spanish message to the log.
 */

const LEVEL_BY_CATEGORY = { accepted: "info", rejected: "warn", offline: "error" };

function createLogNotifier(logger) {
  return {
    notify(outcome) {
      const level = LEVEL_BY_CATEGORY[outcome.category] || "warn";
      logger[level]("notify", { category: outcome.category, code: outcome.code, msg: outcome.message });
    },
  };
}

module.exports = { createLogNotifier };
