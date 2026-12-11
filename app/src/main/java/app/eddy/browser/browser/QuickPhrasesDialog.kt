package app.eddy.browser.browser
import android.content.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
@Composable fun QuickPhrasesDialog(tab: BrowserTab?, phrases: List<String>, onSave: (List<String>) -> Unit, onDismiss: () -> Unit) { val ctx = LocalContext.current; var editIdx by remember { mutableStateOf<Int?>(null) }; var adding by remember { mutableStateOf(false) }; var draft by remember { mutableStateOf("") }; if (adding || editIdx != null) { AlertDialog({ adding = false; editIdx = null }, { TextButton({ val c = draft.trim(); if (c.isNotEmpty()) onSave(if (editIdx != null) phrases.mapIndexed { i, s -> if (i == editIdx) c else s } else phrases + c); adding = false; editIdx = null }) { Text("Guardar") } }, dismissButton = { TextButton({ adding = false; editIdx = null }) { Text("Cancelar") } }, title = { Text(if (editIdx != null) "Editar" else "Nuevo texto") }, text = { Column { OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth(), maxLines = 4); TextButton({ val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager; val t = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty(); if (t.isNotEmpty()) draft = t }) { Text("Pegar") } } }); return }
AlertDialog(onDismiss, { TextButton(onDismiss) { Text("Cerrar") } }, title = { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text("Textos rapidos", fontWeight = FontWeight.Bold); FilledTonalButton({ draft = ""; adding = true }) { Icon(Icons.Rounded.Add, null, Modifier.size(16.dp)); Text(" Anadir") } } }, text = { Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) { phrases.forEachIndexed { idx, txt -> Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) { Row(Modifier.fillMaxWidth().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) { Text(txt, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).clickable { SmartClipboardHelper.injectQuickWord(tab, txt); onDismiss() }.padding(vertical = 8.dp)); IconButton({ SmartClipboardHelper.injectQuickWord(tab, txt); SmartClipboardHelper.triggerSubmitOnPage(tab); onDismiss() }, Modifier.size(32.dp)) { Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary) }; IconButton({ editIdx = idx; draft = txt }, Modifier.size(32.dp)) { Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp)) }; IconButton({ onSave(phrases.filterIndexed { i, _ -> i != idx }) }, Modifier.size(32.dp)) { Icon(Icons.Rounded.Delete, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error) } } } } } }) }
