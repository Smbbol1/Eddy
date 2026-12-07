package app.eddy.browser.browser

/**
 * WebView rejects navigator.clipboard.readText() because it has no paste permission to ask for. This script
 * routes the call to the browser, which asks the user before handing the page any clipboard text.
 */
object ClipboardBridge {
    const val NAME = "EddyClipboard"

    val SOURCE = """
(function () {
  if (window !== window.top || !window.EddyClipboard || !navigator.clipboard) return;
  var bridge = window.EddyClipboard, waiting = [];
  bridge.onmessage = function (e) {
    var w = waiting.shift();
    if (!w) return;
    var r = JSON.parse(e.data);
    if (r.ok) w.resolve(r.text); else w.reject(new DOMException('Read permission denied.', 'NotAllowedError'));
  };
  navigator.clipboard.readText = function () {
    return new Promise(function (resolve, reject) {
      // Same rule as Chrome: only a tap or key press can start a paste, so a page cannot nag on its own.
      if (navigator.userActivation && !navigator.userActivation.isActive) {
        return reject(new DOMException('Read permission denied.', 'NotAllowedError'));
      }
      waiting.push({ resolve: resolve, reject: reject });
      bridge.postMessage('read');
    });
  };
  var origWriteText = navigator.clipboard.writeText ? navigator.clipboard.writeText.bind(navigator.clipboard) : null;
  navigator.clipboard.writeText = function (text) {
    return new Promise(function (resolve, reject) {
      var val = text == null ? '' : String(text);
      waiting.push({ resolve: function () { resolve(); }, reject: reject });
      bridge.postMessage('write:' + val);
    }).catch(function (err) {
      if (origWriteText) return origWriteText(text);
      throw err;
    });
  };
  if (navigator.clipboard.write) {
    var origWrite = navigator.clipboard.write.bind(navigator.clipboard);
    navigator.clipboard.write = function (items) {
      if (Array.isArray(items) && items.length > 0 && items[0] && typeof items[0].getType === 'function') {
        return items[0].getType('text/plain').then(function (blob) {
          return blob.text();
        }).then(function (txt) {
          return navigator.clipboard.writeText(txt);
        }).catch(function () {
          return origWrite(items);
        });
      }
      return origWrite(items);
    };
  }
  var origExec = document.execCommand ? document.execCommand.bind(document) : null;
  if (origExec) {
    document.execCommand = function (cmd, ui, val) {
      var res = origExec(cmd, ui, val);
      if (String(cmd).toLowerCase() === 'copy') {
        try {
          var sel = window.getSelection ? String(window.getSelection()) : '';
          var el = document.activeElement;
          if (!sel && el && (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT')) {
            sel = el.value ? el.value.substring(el.selectionStart || 0, el.selectionEnd || el.value.length) : '';
          }
          if (sel) {
            waiting.push({ resolve: function () {}, reject: function () {} });
            bridge.postMessage('write:' + sel);
          }
        } catch (e) {}
      }
      return res;
    };
  }
})();
""".trimIndent()
}
