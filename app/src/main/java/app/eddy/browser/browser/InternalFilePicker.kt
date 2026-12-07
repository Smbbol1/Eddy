package app.eddy.browser.browser

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings as AndroidSettings
import android.util.Size
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class InternalFileRequest(
    val callback: ValueCallback<Array<Uri>>,
    val params: WebChromeClient.FileChooserParams,
    val useDrawer: Boolean,
)

private data class QuickPhoto(val id: Long, val uri: Uri, val name: String)
private data class QuickFile(val file: File, val uri: Uri, val name: String, val isDir: Boolean, val sizeBytes: Long, val modifiedMs: Long)

private suspend fun loadRecentPhotos(context: Context, limit: Int = 60): List<QuickPhoto> = withContext(Dispatchers.IO) {
    val result = mutableListOf<QuickPhoto>()
    val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME)
    runCatching {
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection, null, null,
            MediaStore.Images.Media.DATE_ADDED + " DESC",
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            while (c.moveToNext() && result.size < limit) {
                val id = c.getLong(idCol)
                val name = c.getString(nameCol) ?: ("IMG_" + id + ".jpg")
                result.add(QuickPhoto(id, ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), name))
            }
        }
    }
    result
}

private suspend fun loadDirectoryItems(context: Context, dir: File): List<QuickFile> = withContext(Dispatchers.IO) {
    val files = dir.listFiles()?.filter { !it.name.startsWith(".") } ?: return@withContext emptyList()
    val authority = context.packageName + ".files"
    files.sortedWith(compareBy<File>({ !it.isDirectory }, { -it.lastModified() })).take(120).map { f ->
        val uri = if (f.isDirectory) Uri.EMPTY else runCatching { FileProvider.getUriForFile(context, authority, f) }.getOrDefault(Uri.fromFile(f))
        QuickFile(f, uri, f.name, f.isDirectory, if (f.isDirectory) 0L else f.length(), f.lastModified())
    }
}

private fun formatFileSize(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InternalFilePickerHost(
    request: InternalFileRequest?,
    onDismiss: () -> Unit,
    onFallbackExternal: (InternalFileRequest) -> Unit,
) {
    if (request == null) return
    if (request.useDrawer) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)).clickable { request.callback.onReceiveValue(null); onDismiss() })
            Surface(
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.88f),
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 4.dp,
            ) { InternalFilePickerContent(request, Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), onDismiss, onFallbackExternal) }
        }
    } else {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { request.callback.onReceiveValue(null); onDismiss() }, sheetState = sheetState) {
            InternalFilePickerContent(request, Modifier.fillMaxWidth().heightIn(min = 420.dp, max = 640.dp).navigationBarsPadding(), onDismiss, onFallbackExternal)
        }
    }
}
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class InternalFileRequest(
    val callback: ValueCallback<Array<Uri>>,
    val params: WebChromeClient.FileChooserParams,
    val useDrawer: Boolean,
)

private data class QuickPhoto(val id: Long, val uri: Uri, val name: String)
private data class QuickFile(val file: File, val uri: Uri, val name: String, val isDir: Boolean, val sizeBytes: Long, val modifiedMs: Long)

private suspend fun loadRecentPhotos(context: Context, limit: Int = 60): List<QuickPhoto> = withContext(Dispatchers.IO) {
    val result = mutableListOf<QuickPhoto>()
    val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME)
    runCatching {
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection, null, null,
            MediaStore.Images.Media.DATE_ADDED + " DESC",
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            while (c.moveToNext() && result.size < limit) {
                val id = c.getLong(idCol)
                val name = c.getString(nameCol) ?: ("IMG_" + id + ".jpg")
                result.add(QuickPhoto(id, ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), name))
            }
        }
    }
    result
}

private suspend fun loadDirectoryItems(context: Context, dir: File): List<QuickFile> = withContext(Dispatchers.IO) {
    val files = dir.listFiles()?.filter { !it.name.startsWith(".") } ?: return@withContext emptyList()
    val authority = context.packageName + ".files"
    files.sortedWith(compareBy<File>({ !it.isDirectory }, { -it.lastModified() })).take(120).map { f ->
        val uri = if (f.isDirectory) Uri.EMPTY else runCatching { FileProvider.getUriForFile(context, authority, f) }.getOrDefault(Uri.fromFile(f))
        QuickFile(f, uri, f.name, f.isDirectory, if (f.isDirectory) 0L else f.length(), f.lastModified())
    }
}

private fun formatFileSize(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InternalFilePickerHost(
    request: InternalFileRequest?,
    onDismiss: () -> Unit,
    onFallbackExternal: (InternalFileRequest) -> Unit,
) {
    if (request == null) return
    if (request.useDrawer) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)).clickable { request.callback.onReceiveValue(null); onDismiss() })
            Surface(
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.88f),
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 4.dp,
            ) { InternalFilePickerContent(request, Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), onDismiss, onFallbackExternal) }
        }
    } else {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { request.callback.onReceiveValue(null); onDismiss() }, sheetState = sheetState) {
            InternalFilePickerContent(request, Modifier.fillMaxWidth().heightIn(min = 420.dp, max = 640.dp).navigationBarsPadding(), onDismiss, onFallbackExternal)
        }
    }
}

@Composable
private fun InternalFilePickerContent(
    request: InternalFileRequest,
    modifier: Modifier,
    onDismiss: () -> Unit,
    onFallbackExternal: (InternalFileRequest) -> Unit,
) {
    val context = LocalContext.current
    val accepts = request.params.acceptTypes.joinToString(",").lowercase()
    var tabIndex by remember { mutableIntStateOf(if ("image" in accepts && "*/*" !in accepts) 0 else 1) }
    val selectedUris = remember { mutableStateListOf<Uri>() }
    val mediaPerm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
    var hasMediaPerm by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, mediaPerm) == PackageManager.PERMISSION_GRANTED) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasMediaPerm = it }
    LaunchedEffect(Unit) { if (!hasMediaPerm) permLauncher.launch(mediaPerm) }

    val photos by produceState<List<QuickPhoto>>(emptyList(), hasMediaPerm) { value = if (hasMediaPerm) loadRecentPhotos(context) else emptyList() }
    val rootDir = remember { Environment.getExternalStorageDirectory() }
    val downloadsDir = remember { Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) }
    var currentDir by remember(tabIndex) { mutableStateOf(if (tabIndex == 1 && downloadsDir.exists()) downloadsDir else rootDir) }
    val files by produceState<List<QuickFile>>(emptyList(), currentDir, tabIndex) { value = if (tabIndex == 0) emptyList() else loadDirectoryItems(context, currentDir) }
    val hasAllFiles = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else true

    fun stageForWebView(uri: Uri, log: MutableList<String>): Uri? {
        val name = UploadAuditor.queryDisplayName(context, uri)
        val mime = context.contentResolver.getType(uri) ?: "desconocido"
        log += "URI origen: $uri | Nombre: $name | MIME: $mime"
        val uploadDir = File(context.cacheDir, "upload").apply { mkdirs() }
        uploadDir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000L }?.forEach { it.delete() }
        val safeName = name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "archivo.bin" }
        val dst = File(uploadDir, System.currentTimeMillis().toString() + "_" + safeName)
        val copyResult = runCatching {
            val ins = if (uri.scheme == "file") {
                val f = File(uri.path ?: error("ruta vacia"))
                if (!f.exists() || !f.canRead()) error("sin permiso lectura POSIX")
                f.inputStream()
            } else {
                context.contentResolver.openInputStream(uri) ?: error("openInputStream null")
            }
            ins.use { input -> dst.outputStream().use { output -> input.copyTo(output) } }
        }
        if (copyResult.isFailure) {
            log += "Fallo lectura directa: ${copyResult.exceptionOrNull()?.message}"
            return null
        }
        log += "Copiado a cache: ${dst.name} (${dst.length()} bytes)"
        return runCatching { FileProvider.getUriForFile(context, context.packageName + ".files", dst) }
            .onSuccess { log += "FileProvider OK: $it" }
            .onFailure { log += "ERROR FileProvider: ${it.message}" }
            .getOrNull()
    }

    fun submitUris(uris: Array<Uri>) {
        val log = mutableListOf<String>()
        log += "Origen: InternalFilePicker | acceptTypes=${request.params.acceptTypes.toList()}"
        val staged = uris.mapNotNull { stageForWebView(it, log) }
        if (staged.isEmpty()) {
            log += "Redirigiendo a selector del sistema..."
            UploadAuditor.record(log, hasError = false)
            onDismiss()
            onFallbackExternal(request)
            return
        }
        staged.forEach { u -> runCatching { context.grantUriPermission(context.packageName, u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        log += "Entregado a WebView: ${staged.size} archivo(s)"
        UploadAuditor.record(log, hasError = false)
        request.callback.onReceiveValue(staged.toTypedArray())
        onDismiss()
    }

    fun toggleUri(uri: Uri) { if (uri in selectedUris) selectedUris.remove(uri) else selectedUris.add(uri) }

    Column(modifier.padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (request.useDrawer) "Panel de archivos" else "Adjuntar rápido", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { UploadAuditor.dialogVisible = true }) { Text("Auditor") }
                TextButton(onClick = { onDismiss(); onFallbackExternal(request) }) { Text("Sistema") }
                IconButton(onClick = { request.callback.onReceiveValue(null); onDismiss() }) { Icon(Icons.Rounded.Close, "Cerrar") }
            }
        }
        if (photos.isNotEmpty()) {
            val latest = photos.first()
            Surface(onClick = { submitUris(arrayOf(latest.uri)) }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Screenshot, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Column(Modifier.weight(1f)) {
                        Text("Adjuntar última captura / foto", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text(latest.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tabIndex == 0, onClick = { tabIndex = 0 }, label = { Text("Fotos / Capturas", maxLines = 1, softWrap = false) }, leadingIcon = { Icon(Icons.Rounded.Image, null, Modifier.size(16.dp)) })
            FilterChip(selected = tabIndex == 1, onClick = { tabIndex = 1; currentDir = downloadsDir }, label = { Text("Descargas", maxLines = 1, softWrap = false) }, leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, Modifier.size(16.dp)) })
            FilterChip(selected = tabIndex == 2, onClick = { tabIndex = 2; currentDir = rootDir }, label = { Text("Carpetas", maxLines = 1, softWrap = false) }, leadingIcon = { Icon(Icons.Rounded.Folder, null, Modifier.size(16.dp)) })
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (tabIndex == 0) {
                if (!hasMediaPerm) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Permiso necesario para ver fotos y capturas", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { permLauncher.launch(mediaPerm) }) { Text("Permitir acceso") }
                    }
                } else {
                    LazyVerticalGrid(columns = GridCells.Fixed(3), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 12.dp), modifier = Modifier.fillMaxSize()) {
                        items(photos, key = { it.id }) { photo ->
                            val isSelected = photo.uri in selectedUris
                            val thumb by produceState<Bitmap?>(null, photo.id) {
                                value = withContext(Dispatchers.IO) { runCatching { context.contentResolver.loadThumbnail(photo.uri, Size(200, 200), null) }.getOrNull() }
                            }
                            Box(
                                modifier = Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .border(if (isSelected) 3.dp else 0.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp))
                                    .clickable { if (selectedUris.isEmpty()) submitUris(arrayOf(photo.uri)) else toggleUri(photo.uri) },
                            ) {
                                thumb?.let { Image(it.asImageBitmap(), photo.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                                Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)).clickable { toggleUri(photo.uri) }, contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.CheckCircle, "Seleccionar", tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    if (!hasAllFiles && Build.VERSION.SDK_INT >= 30) {
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + context.packageName))) }
                                    .onFailure { context.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))) }
                            },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        ) { Text("Activar acceso directo a archivos (.zip, .txt)") }
                    }
                    if (currentDir != rootDir && currentDir.parentFile != null) {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { currentDir = currentDir.parentFile ?: rootDir }.padding(vertical = 8.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(".. / " + currentDir.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        HorizontalDivider()
                    }
                    val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
                        items(files, key = { it.file.absolutePath }) { item ->
                            val isSelected = !item.isDir && item.uri in selectedUris
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface.copy(alpha = 0f))
                                    .clickable { if (item.isDir) currentDir = item.file else if (selectedUris.isEmpty()) submitUris(arrayOf(item.uri)) else toggleUri(item.uri) }
                                    .padding(vertical = 9.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(if (item.isDir) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile, null, tint = if (item.isDir) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                Column(Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (!item.isDir) Text(formatFileSize(item.sizeBytes) + " · " + fmt.format(Date(item.modifiedMs)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (!item.isDir) {
                                    IconButton(onClick = { toggleUri(item.uri) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.CheckCircle, "Seleccionar", tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (selectedUris.isNotEmpty()) {
            Button(onClick = { submitUris(selectedUris.toTypedArray()) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text("Adjuntar (" + selectedUris.size + ")")
            }
        }
    }
}
