package `in`.evorez.browser.passwords

import org.json.JSONObject

/**
 * EVO2-18 page scripts for the built-in password manager.
 *
 * [capture] runs at document start: it watches login forms and, when one is
 * submitted (or its submit button tapped), hands the username/password
 * values to the `EVO_PASSWORDS` bridge. The host is never trusted from the
 * page — the ViewModel takes it from the session's own URL. Capture is
 * best-effort by design: single-page-app logins that never submit a form
 * may be missed, which is announced nowhere because guessing is worse.
 *
 * [probe] reports whether the page has a password field (the address bar
 * then offers filling). [fill] sets the username/password fields the way a
 * trusted input would: through the native setter plus bubbling input and
 * change events, so framework-controlled forms notice the values.
 */
object PasswordScripts {
    val capture: String = """
(function () {
  if (window.__evoPasswordCapture) return;
  window.__evoPasswordCapture = true;
  function usernameNear(form, passwordField) {
    var scope = form || document;
    var inputs = scope.querySelectorAll('input');
    var found = '';
    for (var i = 0; i < inputs.length; i++) {
      var input = inputs[i];
      if (input === passwordField) continue;
      var type = (input.type || '').toLowerCase();
      var ac = (input.getAttribute('autocomplete') || '').toLowerCase();
      if (type === 'password' || type === 'hidden' || type === 'checkbox' || type === 'radio' || type === 'submit') continue;
      if (ac === 'username' || type === 'email' || type === 'text' || type === 'tel') {
        if (input.value) found = input.value;
      }
    }
    return found;
  }
  function send(passwordField) {
    if (!passwordField || !passwordField.value) return;
    var form = passwordField.form;
    try {
      window.EVO_PASSWORDS.post(JSON.stringify({
        u: usernameNear(form, passwordField),
        p: passwordField.value
      }));
    } catch (e) {}
  }
  document.addEventListener('submit', function (event) {
    var form = event.target;
    if (!form || !form.querySelector) return;
    send(form.querySelector('input[type=password]'));
  }, true);
  document.addEventListener('click', function (event) {
    var target = event.target;
    var button = target && target.closest ? target.closest('button,input[type=submit],input[type=image]') : null;
    if (!button) return;
    var scope = button.form || document;
    var passwordField = scope.querySelector ? scope.querySelector('input[type=password]') : null;
    if (passwordField) setTimeout(function () { send(passwordField); }, 30);
  }, true);
})();
"""

    /** `true` when the page shows a password field worth offering a fill for. */
    val probe: String = "!!document.querySelector('input[type=password]:not([disabled])')"

    fun fill(username: String, password: String): String {
        val user = JSONObject.quote(username)
        val pass = JSONObject.quote(password)
        return """
(function () {
  var pw = document.querySelector('input[type=password]:not([disabled])');
  if (!pw) return false;
  function setValue(el, value) {
    try {
      var proto = Object.getPrototypeOf(el);
      var descriptor = Object.getOwnPropertyDescriptor(proto, 'value') ||
        Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
      if (descriptor && descriptor.set) descriptor.set.call(el, value);
      else el.value = value;
    } catch (e) { el.value = value; }
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
  }
  var user = $user;
  if (user) {
    var scope = pw.form || document;
    var inputs = scope.querySelectorAll('input');
    for (var i = 0; i < inputs.length; i++) {
      var input = inputs[i];
      if (input === pw) continue;
      var type = (input.type || '').toLowerCase();
      var ac = (input.getAttribute('autocomplete') || '').toLowerCase();
      if (ac === 'username' || type === 'email' || type === 'text' || type === 'tel') {
        setValue(input, user);
        break;
      }
    }
  }
  setValue(pw, $pass);
  return true;
})();
"""
    }
}
