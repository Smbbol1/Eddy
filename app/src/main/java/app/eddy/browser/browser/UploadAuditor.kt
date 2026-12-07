package app.eddy.browser.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object UploadAuditor {
    var dialogVisible by mutableStateOf(false)
    var autoOpenOnError by mutableStateOf(true)
    var lastReport by mutableStateOf("Sin intentos de adjuntar archivos registrados todavia.")
        private set

    fun queryDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") return uri.lastPathSegment ?: "archivo"
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = c.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "archivo" } ?: "archivo"
    }

    fun querySize(context: Context, uri: Uri): Long {
        if (uri.scheme == "file") {
            return runCatching { java.io.File(uri.path ?: "").length() }.getOrDefault(-1L)
        }
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !c.isNull(idx)) return c.getLong(idx)
                }
            }
        }
        return -1L
    }

    fun record(lines: List<String>, hasError: Boolean) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        lastReport = buildString {
            appendLine("=== AUDITOR DE ADJUNTOS ($ts) ===")
            lines.forEach { appendLine(it) }
        }.trim()
        if (hasError && autoOpenOnError) {
            dialogVisible = true
        }
    }

    fun copyToClipboard(context: Context) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText("EddyUploadAudit", lastReport))
    }
}

@Composable
fun UploadAuditDialog() {
    if (!UploadAuditor.dialogVisible) return
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = { UploadAuditor.dialogVisible = false },
        title = { Text("Auditor de adjuntos en vivo") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(
                    text = UploadAuditor.lastReport,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(Modifier.height(8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                UploadAuditor.copyToClipboard(context)
                UploadAuditor.dialogVisible = false
            }) {
                Text("Copiar informe")
            }
        },
        dismissButton = {
            TextButton(onClick = { UploadAuditor.dialogVisible = false }) {
                Text("Cerrar")
            }
        },
    )
}
