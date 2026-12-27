/*
 * «Mostrar contraseña» toggle of the password fields (#935; WCAG 1.3.1, 2.1.1, 2.4.7, 4.1.2, 4.1.3).
 *
 * The button comes from fragments/components.html :: passwordToggle. It is rendered with the `hidden`
 * attribute, so without JavaScript (or if this file fails to load) it never appears and the field works as
 * before. This script reveals it and, on click, switches the controlled inputs between type="password" and
 * type="text". The ids of the inputs are listed in the button's aria-controls (more than one for the
 * new-password forms, where the confirmation field must toggle together with the first one).
 *
 * - The button keeps focus: nothing here moves it. The new state reaches assistive technology through the
 *   button's own text (its accessible name flips between the two labels, so it carries no aria-pressed:
 *   a toggle must not change its name AND its pressed state) and through a polite status region.
 * - The password is shown again as hidden when the form is submitted, and when the page is left or restored
 *   from the back/forward cache (pagehide / pageshow), so it is never left on screen.
 * - The value is never read, copied, stored or sent: only the `type` of the inputs changes. The
 *   autocomplete attribute is not touched.
 * - All copy comes from data-* attributes set by the template; no text lives here.
 *
 * No inline script and no dependencies: it loads as a same-origin file, so it also holds under a strict
 * Content-Security-Policy (script-src 'self').
 */
(function () {
  'use strict';

  var READY = 'data-password-toggle-ready';

  function inputsOf(button) {
    var ids = (button.getAttribute('aria-controls') || '').split(/\s+/);
    var inputs = [];
    ids.forEach(function (id) {
      var input = id && document.getElementById(id);
      if (input && input.tagName === 'INPUT') {
        inputs.push(input);
      }
    });
    return inputs;
  }

  function init(button) {
    var inputs = inputsOf(button);
    if (inputs.length === 0 || button.hasAttribute(READY)) {
      return;
    }
    button.setAttribute(READY, '');

    var status = button.parentNode.querySelector('[data-password-toggle-status]');
    var shown = false;

    // announce is false for the automatic re-hide, which must not talk to the user.
    function render(visible, announce) {
      shown = visible;
      inputs.forEach(function (input) {
        input.type = visible ? 'text' : 'password';
        if (visible) {
          // A visible password is a plain text field to the keyboard: keep it verbatim.
          input.setAttribute('autocapitalize', 'none');
          input.setAttribute('autocorrect', 'off');
          input.setAttribute('spellcheck', 'false');
        }
      });
      button.textContent = button.getAttribute(visible ? 'data-label-hide' : 'data-label-show');
      if (status) {
        status.textContent = announce ? button.getAttribute(visible ? 'data-status-shown' : 'data-status-hidden') : '';
      }
    }

    function hide() {
      if (shown) {
        render(false, false);
      }
    }

    button.addEventListener('click', function () {
      render(!shown, true);
    });

    var form = inputs[0].form;
    if (form) {
      form.addEventListener('submit', hide);
    }
    window.addEventListener('pagehide', hide);
    window.addEventListener('pageshow', hide);

    button.hidden = false;
  }

  document.querySelectorAll('[data-password-toggle]').forEach(init);
})();
