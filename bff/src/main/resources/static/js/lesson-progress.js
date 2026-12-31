/*
 * Resume and save the playback position of the lesson player (#364, US-VIRTUAL-005).
 *
 * lesson.html renders this script, and the data-* attributes it reads, only for a signed-in student who can play the
 * lesson. The player is the native <video> element:
 *
 * - Resume: the saved position comes from the server in data-start-seconds and is applied once the metadata (the
 *   duration) is known. A position within END_MARGIN_SECONDS of the end, or past it, starts from 0 instead: the
 *   student already reached the end, so they are back to watch it again, not to see the last frame.
 * - Save: PUT {"positionSeconds": n} to data-progress-url (a BFF route; the browser never sees an API token) every
 *   SAVE_INTERVAL_MS while playing, on pause, and when the page is hidden or left (visibilitychange / pagehide).
 *   fetch with keepalive lets the last save outlive the page; navigator.sendBeacon cannot send the CSRF header.
 *   A position of 0, or the one saved last, is not sent again.
 * - Best effort: a failed save is silent and the position is retried on the next cycle. Nothing here blocks or
 *   changes playback, and nothing here completes the lesson: only the «Marcar como completada» form does, never the
 *   end of the video.
 *
 * Every read and write of the <video> (position, seeking, duration, events) goes through nativePlayer(): the single
 * place to replace if the player becomes an embedded iframe (Bunny Stream, #525). The saving logic only sees its
 * position()/duration()/seekTo()/on() interface.
 *
 * No inline script and no dependencies: a same-origin file, so it holds under a strict
 * Content-Security-Policy (script-src 'self').
 */
(function () {
  'use strict';

  var SAVE_INTERVAL_MS = 15000;
  var END_MARGIN_SECONDS = 10;

  /*
   * Player adapter: the only code that touches the media element. Returns null when the page has no trackable
   * player. on(name, handler) accepts 'ready' (metadata known, fired once), 'play', 'pause' and 'ended'.
   */
  function nativePlayer() {
    var video = document.querySelector('video[data-progress-url]');
    if (!video) {
      return null;
    }
    return {
      element: video,
      position: function () {
        return video.currentTime || 0;
      },
      duration: function () {
        return video.duration;
      },
      seekTo: function (seconds) {
        try {
          video.currentTime = seconds;
        } catch (ignored) {
          // Not seekable yet or at all: play from the start rather than fail.
        }
      },
      on: function (name, handler) {
        if (name === 'ready') {
          if (video.readyState >= 1) {
            handler();
          } else {
            video.addEventListener('loadedmetadata', handler, { once: true });
          }
          return;
        }
        video.addEventListener(name, handler);
      }
    };
  }

  var player = nativePlayer();
  if (!player || typeof window.fetch !== 'function') {
    return;
  }

  var config = player.element;
  var url = config.getAttribute('data-progress-url');
  var csrfHeader = config.getAttribute('data-csrf-header');
  var csrfToken = config.getAttribute('data-csrf-token');
  var start = parseInt(config.getAttribute('data-start-seconds'), 10);
  if (!(start > 0)) {
    start = 0;
  }
  var lastSaved = start;
  var timer = null;

  function resume() {
    var duration = player.duration();
    var target = start;
    if (isFinite(duration) && duration > 0 && target >= duration - END_MARGIN_SECONDS) {
      target = 0;
    }
    if (target > 0) {
      player.seekTo(target);
    }
  }

  function save() {
    var position = Math.floor(player.position());
    if (position <= 0 || position === lastSaved) {
      return;
    }
    var previous = lastSaved;
    lastSaved = position;

    var headers = { 'Content-Type': 'application/json' };
    if (csrfHeader && csrfToken) {
      headers[csrfHeader] = csrfToken;
    }
    function retryLater() {
      // Only if no newer save happened meanwhile; the next cycle sends this position again.
      if (lastSaved === position) {
        lastSaved = previous;
      }
    }
    try {
      window.fetch(url, {
        method: 'PUT',
        headers: headers,
        body: JSON.stringify({ positionSeconds: position }),
        credentials: 'same-origin',
        keepalive: true
      }).then(function (response) {
        // A redirect means the session is gone (login page): not saved.
        if (!response.ok || response.redirected) {
          retryLater();
        }
      }, retryLater);
    } catch (ignored) {
      retryLater();
    }
  }

  function stopTimer() {
    if (timer !== null) {
      window.clearInterval(timer);
      timer = null;
    }
  }

  player.on('ready', resume);
  player.on('play', function () {
    stopTimer();
    timer = window.setInterval(save, SAVE_INTERVAL_MS);
  });
  player.on('pause', function () {
    stopTimer();
    save();
  });
  // The end of the video only stops the timer (pause already saved where it stopped); it never completes the lesson.
  player.on('ended', stopTimer);

  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'hidden') {
      save();
    }
  });
  window.addEventListener('pagehide', function () {
    stopTimer();
    save();
  });
})();
