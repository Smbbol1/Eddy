package app.eddy.browser.browser

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.File

sealed class PastedAttachment {
    data class TextDocument(val file: File, val content: String, val charCount: Int) : PastedAttachment()
    data class ImageAttachment(val file: File, val bitmap: Bitmap, val mimeType: String) : PastedAttachment()
}

object SmartClipboardHelper {
    val voiceAutoStopSignal = java.util.concurrent.atomic.AtomicInteger(0)
    fun requestVoiceStop() { voiceAutoStopSignal.incrementAndGet() }

    fun readClipboardAttachment(context: Context, txtThreshold: Int): PastedAttachment? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        val item = clip.getItemAt(0)
        val desc = clip.description

        val uri: Uri? = item.uri
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: ""
            if (mime.startsWith("image/") || desc.hasMimeType("image/*")) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val bmp = BitmapFactory.decodeStream(stream) ?: return@use
                        val outFile = File(context.cacheDir, "pasted_image_${System.currentTimeMillis()}.png")
                        outFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
                        return PastedAttachment.ImageAttachment(outFile, bmp, "image/png")
                    }
                }
            }
        }

        val text = item.coerceToText(context)?.toString().orEmpty()
        if (text.length >= txtThreshold) {
            val outFile = File(context.cacheDir, "texto_pegado_${System.currentTimeMillis()}.txt")
            outFile.writeText(text)
            return PastedAttachment.TextDocument(outFile, text, text.length)
        }
        return null
    }

    fun sendAttachmentToWeb(tab: BrowserTab?, attachment: PastedAttachment, promptText: String) {
        val web = tab?.webView ?: return
        val (b64, fileName, mime) = when (attachment) {
            is PastedAttachment.TextDocument -> Triple(
                Base64.encodeToString(attachment.content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP),
                attachment.file.name,
                "text/plain"
            )
            is PastedAttachment.ImageAttachment -> {
                val baos = ByteArrayOutputStream()
                attachment.bitmap.compress(Bitmap.CompressFormat.PNG, 90, baos)
                Triple(Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP), attachment.file.name, "image/png")
            }
        }
        val safePrompt = promptText.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n")
        val js = """
            (function() {
                const raw = atob('$b64');
                const bytes = new Uint8Array(raw.length);
                for (let i = 0; i < raw.length; i++) bytes[i] = raw.charCodeAt(i);
                const file = new File([bytes], '$fileName', { type: '$mime' });
                const dt = new DataTransfer();
                dt.items.add(file);
                const fileInput = document.querySelector('input[type="file"]');
                if (fileInput) {
                    fileInput.files = dt.files;
                    fileInput.dispatchEvent(new Event('change', { bubbles: true }));
                } else {
                    const target = document.activeElement || document.body;
                    target.dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true }));
                }
                if ('$safePrompt'.length > 0) {
                    const box = document.querySelector('textarea, [contenteditable="true"], input[type="text"]');
                    if (box) {
                        if (box.tagName === 'TEXTAREA' || box.tagName === 'INPUT') {
                            box.value = '$safePrompt';
                            box.dispatchEvent(new Event('input', { bubbles: true }));
                        } else {
                            box.innerText = '$safePrompt';
                            box.dispatchEvent(new Event('input', { bubbles: true }));
                        }
                    }
                }
            })();
        """.trimIndent()
        web.evaluateJavascript(js, null)
    }

    fun copyFromPage(context: Context, tab: BrowserTab?) {
        val web = tab?.webView
        if (web == null || tab.isHome) { Toast.makeText(context, "Abre una pagina para copiar", Toast.LENGTH_SHORT).show(); return }
        val js = "(function(){var s=window.getSelection?window.getSelection().toString():"+chr(39)+chr(39)+";if(s&&s.trim().length>0)return s;var e=document.activeElement;if(e&&(e.tagName==="+chr(39)+"TEXTAREA"+chr(39)+"||e.tagName==="+chr(39)+"INPUT"+chr(39)+")&&e.value)return e.value;if(e&&e.isContentEditable&&e.innerText)return e.innerText;return location.href;})()"
        web.evaluateJavascript(js) { res ->
            val raw = res?.trim()?.removeSurrounding("\"") ?: ""
            val unesc = raw.replace("\\n", "\n").replace("\\t", "\t").replace("\\\"", "\"").replace("\\\\", "\\")
            if (unesc.isNotEmpty() && unesc != "null") {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("eddy_copy", unesc))
                Toast.makeText(context, "Copiado", Toast.LENGTH_SHORT).show()
            } else { Toast.makeText(context, "Nada para copiar", Toast.LENGTH_SHORT).show() }
        }
    }

    fun pasteDirectToPage(context: Context, tab: BrowserTab?, txtThreshold: Int) {
        val web = tab?.webView
        if (web == null || tab.isHome) {
            Toast.makeText(context, "Abre una página para pegar", Toast.LENGTH_SHORT).show()
            return
        }
        val att = readClipboardAttachment(context, txtThreshold)
        if (att != null) {
            sendAttachmentToWeb(tab, att, "")
            Toast.makeText(context, "Adjunto pegado en la página", Toast.LENGTH_SHORT).show()
            return
        }
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (text.isEmpty()) {
            Toast.makeText(context, "Portapapeles vacío", Toast.LENGTH_SHORT).show()
            return
        }
        val b64 = Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val js = """
            (function() {
                const bin = atob('$b64');
                const bytes = new Uint8Array(bin.length);
                for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
                const txt = new TextDecoder('utf-8').decode(bytes);
                let el = document.activeElement;
                const isEditable = el && (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT' || el.isContentEditable);
                if (!isEditable) {
                    el = document.querySelector('textarea:not([disabled]), [contenteditable="true"], input[type="text"]:not([disabled]), input[type="search"]:not([disabled])');
                }
                if (!el) return;
                el.focus();
                if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
                    const proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
                    const setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set;
                    const start = el.selectionStart ?? el.value.length;
                    const end = el.selectionEnd ?? el.value.length;
                    const next = el.value.slice(0, start) + txt + el.value.slice(end);
                    if (setter) setter.call(el, next); else el.value = next;
                    el.selectionStart = el.selectionEnd = start + txt.length;
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                } else {
                    document.execCommand('insertText', false, txt);
                }
            })();
        """.trimIndent()
        web.evaluateJavascript(js, null)
        Toast.makeText(context, "Pegado", Toast.LENGTH_SHORT).show()
    }

    fun injectVoiceSegment(tab: BrowserTab?, text: String, isFinal: Boolean, prevPartialLen: Int): Int {
        val web = tab?.webView ?: return 0
        if (tab.isHome || text.isEmpty()) return prevPartialLen
        val finalStr = if (isFinal) "$text " else text
        val b64 = Base64.encodeToString(finalStr.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val js = "(function() {" +
            "const bin = atob('" + b64 + "');" +
            "const bytes = new Uint8Array(bin.length);" +
            "for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);" +
            "const txt = new TextDecoder('utf-8').decode(bytes);" +
            "let el = document.activeElement;" +
            "const isEditable = el && (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT' || el.isContentEditable);" +
            "if (!isEditable) {" +
            "el = document.querySelector('textarea:not([disabled]), [contenteditable=true], input[type=text]:not([disabled]), input[type=search]:not([disabled])');" +
            "}" +
            "if (!el) return;" +
            "const prevAttr = el.getAttribute('inputmode');" +
            "el.setAttribute('inputmode', 'none');" +
            "el.focus({ preventScroll: true });" +
            "if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {" +
            "const proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;" +
            "const setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set;" +
            "const cur = el.value || '';" +
            "const endPos = el.selectionEnd ?? cur.length;" +
            "const startPos = " + prevPartialLen + " > 0 ? Math.max(0, endPos - " + prevPartialLen + ") : (el.selectionStart ?? endPos);" +
            "const next = cur.slice(0, startPos) + txt + cur.slice(endPos);" +
            "if (setter) setter.call(el, next); else el.value = next;" +
            "el.selectionStart = el.selectionEnd = startPos + txt.length;" +
            "el.dispatchEvent(new Event('input', { bubbles: true }));" +
            "el.dispatchEvent(new Event('change', { bubbles: true }));" +
            "} else {" +
            "const sel = window.getSelection();" +
            "if (" + prevPartialLen + " > 0 && sel && sel.rangeCount > 0) {" +
            "for (let i = 0; i < " + prevPartialLen + "; i++) { sel.modify('extend', 'backward', 'character'); }" +
            "sel.deleteFromDocument();" +
            "}" +
            "document.execCommand('insertText', false, txt);" +
            "}" +
            "if (!window.__eddyVoiceHook) { window.__eddyVoiceHook = true; document.addEventListener('pointerdown',function(e){var t=e.target;if(t&&(t.tagName=='TEXTAREA'||t.tagName=='INPUT'||t.isContentEditable)){t.removeAttribute('inputmode');window.__eddyUserTouched=true;}},true);document.addEventListener('keydown',function(e){if(e.key!='Enter')window.__eddyUserTouched=true;},true); document.addEventListener('pointerdown', function(e) { if (e.target && (e.target.tagName === 'TEXTAREA' || e.target.tagName === 'INPUT' || e.target.isContentEditable)) { e.target.removeAttribute('inputmode'); window.__eddyUserTouched = true; } }, true); document.addEventListener('keydown', function(e) { if (e.key !== 'Enter') window.__eddyUserTouched = true; }, true); document.addEventListener('keydown', function(e) { if (e.key === 'Enter' && !e.shiftKey) window.__eddyChatSubmitted = true; }, true); document.addEventListener('click', function(e) { var b = e.target && e.target.closest ? e.target.closest('button,[role=button]') : null; if (b && !b.disabled) { var t = ((b.getAttribute('aria-label')||'')+(b.getAttribute('data-testid')||'')+(b.textContent||'')).toLowerCase(); if (t.indexOf('send')!==-1 || t.indexOf('enviar')!==-1 || b.type==='submit') window.__eddyChatSubmitted = true; } }, true); }" +
            "setTimeout(function() { if (prevAttr === null) el.removeAttribute('inputmode'); else el.setAttribute('inputmode', prevAttr); }, 60);" +
            "})();"
        web.evaluateJavascript(js, null)
        return if (isFinal) 0 else finalStr.length
    }

    fun injectNumpadKey(tab: BrowserTab?, key: String) {
        val web = tab?.webView ?: return
        if (tab.isHome || key.isEmpty()) return
        val isBackspace = key == "BACKSPACE"
        val safeKey = if (isBackspace) "" else key.take(1)
        val js = "(function() {" +
            "let el = document.activeElement;" +
            "const isEditable = el && (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT' || el.isContentEditable);" +
            "if (!isEditable) {" +
            "el = document.querySelector('textarea:not([disabled]), [contenteditable=true], input[type=text]:not([disabled]), input[type=search]:not([disabled])');" +
            "}" +
            "if (!el) return;" +
            "const prevAttr = el.getAttribute('inputmode');" +
            "el.setAttribute('inputmode', 'none');" +
            "el.focus({ preventScroll: true });" +
            "if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {" +
            "const proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;" +
            "const setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set;" +
            "const cur = el.value || '';" +
            "const start = el.selectionStart ?? cur.length;" +
            "const end = el.selectionEnd ?? cur.length;" +
            "let next = cur; let pos = start;" +
            "if (" + (if (isBackspace) "true" else "false") + ") {" +
            "if (start !== end) { next = cur.slice(0, start) + cur.slice(end); pos = start; }" +
            "else if (start > 0) { next = cur.slice(0, start - 1) + cur.slice(end); pos = start - 1; }" +
            "} else {" +
            "next = cur.slice(0, start) + '" + safeKey + "' + cur.slice(end); pos = start + 1;" +
            "}" +
            "if (setter) setter.call(el, next); else el.value = next;" +
            "el.selectionStart = el.selectionEnd = pos;" +
            "el.dispatchEvent(new Event('input', { bubbles: true }));" +
            "el.dispatchEvent(new Event('change', { bubbles: true }));" +
            "} else {" +
            "if (" + (if (isBackspace) "true" else "false") + ") { document.execCommand('delete', false, null); }" +
            "else { document.execCommand('insertText', false, '" + safeKey + "'); }" +
            "}" +
            "setTimeout(function() { if (prevAttr === null) el.removeAttribute('inputmode'); else el.setAttribute('inputmode', prevAttr); }, 60);" +
            "})();"
        web.evaluateJavascript(js, null)
    }

    fun injectQuickWord(tab: BrowserTab?, word: String) {
        val web = tab?.webView ?: return
        if (tab.isHome || word.isEmpty()) return
        val b64 = Base64.encodeToString(word.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val js = "(function() {" +
            "const bin = atob('" + b64 + "');" +
            "const bytes = new Uint8Array(bin.length);" +
            "for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);" +
            "const txt = new TextDecoder('utf-8').decode(bytes);" +
            "let el = document.activeElement;" +
            "const isEditable = el && (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT' || el.isContentEditable);" +
            "if (!isEditable) {" +
            "el = document.querySelector('textarea:not([disabled]), [contenteditable=true], input[type=text]:not([disabled]), input[type=search]:not([disabled])');" +
            "}" +
            "if (!el) return;" +
            "const prevAttr = el.getAttribute('inputmode');" +
            "el.setAttribute('inputmode', 'none');" +
            "el.focus({ preventScroll: true });" +
            "if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {" +
            "const proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;" +
            "const setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set;" +
            "const cur = el.value || '';" +
            "const start = el.selectionStart ?? cur.length;" +
            "const end = el.selectionEnd ?? cur.length;" +
            "const next = cur.slice(0, start) + txt + cur.slice(end);" +
            "if (setter) setter.call(el, next); else el.value = next;" +
            "el.selectionStart = el.selectionEnd = start + txt.length;" +
            "el.dispatchEvent(new Event('input', { bubbles: true }));" +
            "el.dispatchEvent(new Event('change', { bubbles: true }));" +
            "} else {" +
            "document.execCommand('insertText', false, txt);" +
            "}" +
            "setTimeout(function() { if (prevAttr === null) el.removeAttribute('inputmode'); else el.setAttribute('inputmode', prevAttr); }, 60);" +
            "})();"
        web.evaluateJavascript(js, null)
    }

    fun triggerSubmitOnPage(tab: BrowserTab?) {
        requestVoiceStop()
        val web = tab?.webView ?: return
        if (tab.isHome) return
        val js = "(function() {" +
            "const selectors = [" +
            "'button[data-testid*=send]:not([disabled])'," +
            "'button[aria-label*=Send]:not([disabled])'," +
            "'button[aria-label*=Enviar]:not([disabled])'," +
            "'button[type=submit]:not([disabled])'" +
            "];" +
            "for (let i = 0; i < selectors.length; i++) {" +
            "const btn = document.querySelector(selectors[i]);" +
            "if (btn && btn.offsetParent !== null) { btn.click(); return; }" +
            "}" +
            "let el = document.activeElement;" +
            "const isEditable = el && (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT' || el.isContentEditable);" +
            "if (!isEditable) {" +
            "el = document.querySelector('textarea:not([disabled]), [contenteditable=true], input[type=text]:not([disabled])');" +
            "}" +
            "if (!el) return;" +
            "el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true }));" +
            "el.dispatchEvent(new KeyboardEvent('keypress', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true }));" +
            "el.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));" +
            "})();"
        web.evaluateJavascript(js, null)
    }
}
