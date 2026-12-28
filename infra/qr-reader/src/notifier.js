"use strict";

/**
 * Notifier interface: `notify(outcome)` where outcome is the result of
 * `outcome.toOutcome` (`{category, code, message}`, category one of
 * accepted | rejected | offline). It may return a promise.
 *
 * Implementations: the log notifier (Spanish message in the journal) and the
 * GPIO buzzer (`buzzer.js`, one pattern per category). The composite runs
 * several of them without letting one hold up or break the others.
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

/**
 * Fans one outcome out to several notifiers, in order. A notifier that throws
 * or rejects is logged and skipped; none is awaited, so a slow one (a stuck
 * buzzer process) can never delay the check-in answer.
 * @param {Array<{notify: Function}>} notifiers
 * @param {{error: Function}} logger
 */
function createCompositeNotifier(notifiers, logger) {
  const report = (e) => logger.error("notifier_failed", { error: e && e.name });
  return {
    notify(outcome) {
      for (const notifier of notifiers) {
        try {
          const result = notifier.notify(outcome);
          if (result && typeof result.then === "function") result.then(undefined, report);
        } catch (e) {
          report(e);
        }
      }
    },
  };
}

module.exports = { createLogNotifier, createCompositeNotifier };
