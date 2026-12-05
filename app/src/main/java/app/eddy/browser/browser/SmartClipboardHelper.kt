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
        val js = '''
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
        '''.trimIndent()
        web.evaluateJavascript(js, null)
        Toast.makeText(context, "Pegado", Toast.LENGTH_SHORT).show()
    }
}
