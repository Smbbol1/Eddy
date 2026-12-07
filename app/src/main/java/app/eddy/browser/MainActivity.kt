package app.eddy.browser

import app.eddy.browser.util.str
import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Rational
import android.webkit.MimeTypeMap
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import android.print.PrintAttributes
import android.print.PrintManager
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withStarted
import app.eddy.browser.browser.BrowserRoot
import app.eddy.browser.privacy.ExitCleanupService
import app.eddy.browser.settings.AppIcon
import app.eddy.browser.browser.BrowserViewModel
import app.eddy.browser.browser.MediaService
import app.eddy.browser.browser.UiEffect
import app.eddy.browser.data.models.ThemeMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    companion object {
        const val ACTION_OPEN_DOWNLOADS = BrowserViewModel.MAIN_OPEN_DOWNLOADS
        private const val ACTION_PIP_TOGGLE_PLAY = "app.eddy.browser.PIP_TOGGLE_PLAY"
        private const val ACTION_PIP_TOGGLE_MUTE = "app.eddy.browser.PIP_TOGGLE_MUTE"
    }

    private val vm: BrowserViewModel by viewModels()

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var cameraUri: Uri? = null
    private var permissionWaiter: CompletableDeferred<Map<String, Boolean>>? = null
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var pipWebMuted = false
    private var pipWebPlaying = true
    private var pipClosedPending = false

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PIP_TOGGLE_PLAY -> {
                    if (customView != null && !vm.mediaPlayer.isActive) {
                        pipWebPlaying = !pipWebPlaying
                        val js = if (pipWebPlaying) {
                            "document.querySelectorAll('video,audio').forEach(function(m){m.play();})"
                        } else {
                            "document.querySelectorAll('video,audio').forEach(function(m){m.pause();})"
                        }
                        vm.tabs.selected?.webView?.evaluateJavascript(js, null)
                    } else {
                        vm.mediaPlayer.togglePlayPause()
                    }
                    updatePipParams()
                }
                ACTION_PIP_TOGGLE_MUTE -> {
                    if (customView != null && !vm.mediaPlayer.isActive) {
                        pipWebMuted = !pipWebMuted
                        val js = if (pipWebMuted) {
                            "if(window.__eddyMuteHook){clearInterval(window.__eddyMuteHook);window.__eddyMuteHook=null;}document.querySelectorAll('video,audio').forEach(function(m){m.muted=true;m.volume=0;})"
                        } else {
                            "if(window.__eddyMuteHook){clearInterval(window.__eddyMuteHook);window.__eddyMuteHook=null;}document.querySelectorAll('video,audio').forEach(function(m){m.muted=false;m.volume=1.0;if(m.paused)m.play();})"
                        }
                        vm.tabs.selected?.webView?.evaluateJavascript(js, null)
                    } else {
                        vm.mediaPlayer.toggleMute()
                    }
                    updatePipParams()
                }
            }
        }
    }

    private val fileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = fileCallback ?: return@registerForActivityResult
        fileCallback = null
        val collected = mutableListOf<Uri>()
        if (result.resultCode == RESULT_OK) {
            val data = result.data
            val clip = data?.clipData
            if (clip != null && clip.itemCount > 0) {
                for (i in 0 until clip.itemCount) {
                    clip.getItemAt(i)?.uri?.let { collected.add(it) }
                }
            } else {
                data?.data?.let { collected.add(it) }
            }
            if (collected.isEmpty()) {
                WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)?.let { collected.addAll(it) }
            }
            if (collected.isEmpty()) {
                cameraUri?.takeIf { uri -> uri.path?.let { File(cacheDir, "capture/" + File(it).name).length() > 0 } == true }?.let { collected.add(it) }
            }
        }
        val capture = cameraUri
        val log = mutableListOf<String>()
        log += "Origen: SystemPicker | resultCode=${result.resultCode} | items=${collected.size}"
        val filtered = collected.distinct().filter { it == capture || isForeignContent(it) }
        var hadError = result.resultCode == RESULT_OK && filtered.isEmpty()
        if (hadError) log += "Alerta: resultCode=OK pero 0 URIs validas (collected=$collected)"
        val staged = filtered.mapNotNull { uri ->
            if (uri == capture) {
                log += "Captura camara: $uri"
                return@mapNotNull uri
            }
            val name = app.eddy.browser.browser.UploadAuditor.queryDisplayName(this, uri)
            val mime = contentResolver.getType(uri) ?: "desconocido"
            val size = app.eddy.browser.browser.UploadAuditor.querySize(this, uri)
            log += "URI sistema: $uri"
            log += "Nombre: $name | MIME: $mime | Size: $size"
            val uploadDir = File(cacheDir, "upload").apply { mkdirs() }
            uploadDir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000L }?.forEach { it.delete() }
            val safeName = name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "upload.bin" }
            val dst = File(uploadDir, System.currentTimeMillis().toString() + "_" + safeName)
            val copied = runCatching {
                val ins = contentResolver.openInputStream(uri) ?: error("openInputStream devolvio null")
                ins.use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
            }
            if (copied.isFailure) {
                hadError = true
                log += "ERROR copiando desde SystemPicker: ${copied.exceptionOrNull()?.message}"
                uri
            } else {
                log += "Copiado a cache OK: ${dst.name} (${dst.length()} bytes)"
                runCatching {
                    FileProvider.getUriForFile(this, "$packageName.files", dst)
                }.onSuccess {
                    grantUriPermission(packageName, it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    log += "FileProvider final: $it"
                }.getOrElse {
                    hadError = true
                    log += "ERROR FileProvider: ${it.message}"
                    uri
                }
            }
        }
        val uris = staged.toTypedArray().takeIf { it.isNotEmpty() }
        log += "Callback final: ${uris?.size ?: 0} archivo(s) enviados a WebView"
        app.eddy.browser.browser.UploadAuditor.record(log, hasError = hadError)
        cameraUri = null
        callback.onReceiveValue(uris)
    }

    private fun isForeignContent(uri: Uri): Boolean {
        if (uri.scheme != android.content.ContentResolver.SCHEME_CONTENT) return false
        val authority = uri.authority ?: return false
        if (authority.startsWith(packageName)) return false
        return packageManager.resolveContentProvider(authority, 0)?.packageName != packageName
    }

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        permissionWaiter?.complete(result)
        permissionWaiter = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.registerReceiver(
            this,
            pipActionReceiver,
            IntentFilter().apply {
                addAction(ACTION_PIP_TOGGLE_PLAY)
                addAction(ACTION_PIP_TOGGLE_MUTE)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        vm.tabs.onActivityCreated(this)
        setContent {
            val settings by vm.settingsState.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val incognito = vm.tabs.selected?.incognito == true
            val dark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            } || incognito
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                window.isNavigationBarContrastEnforced = false
                onDispose {}
            }
            LaunchedEffect(vm.fullscreen) { if (customView == null) applySystemBars() }
            BrowserRoot(vm)
        }
        lifecycleScope.launch {
            // A permission dialog/file picker can stop this Activity. Do not cancel the
            // in-flight effect after removing it from the channel.
            vm.effectFlow.collect { effect ->
                try {
                    lifecycle.withStarted { }
                    handleEffect(effect)
                } finally {
                    if (effect is UiEffect.RequestPermissions) effect.result.complete(emptyMap())
                }
            }
        }
        lifecycleScope.launch {
            // The service only matters once the task is swiped away, so it is started, not bound.
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                vm.settingsState.collect { if (it.clearOnExit) ExitCleanupService.arm(this@MainActivity) }
            }
        }
        if (savedInstanceState == null) vm.handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        vm.handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        vm.tabs.selected?.webView?.onResume()
    }

    override fun onStop() {
        super.onStop()
        if (pipClosedPending) {
            pipClosedPending = false
            closePipPlaybackCompletely()
        }
        vm.onStop()
        // pauseTimers is process-wide: reopening on a home or dormant tab cannot resume it.
        // Pause only this view, and keep background playback running.
        val activeView = vm.tabs.selected?.webView
        if (!MediaService.isPlaying(this) && activeView?.keepVisibleInBg != true) activeView?.onPause()
        if (!isChangingConfigurations) AppIcon.applyPending(this)
    }

    override fun onResume() {
        super.onResume()
        pipClosedPending = false
        if (!vm.mediaPlayer.isPlaying) MediaService.stop(this)
    }

    // Started while still in the foreground: Android refuses a foreground-service start once the app is backgrounded.
    override fun onPause() {
        super.onPause()
        if (!pipClosedPending && MediaService.isPlaying(this)) MediaService.start(this) else if (!pipClosedPending && vm.tabs.hasProtectedAiTab()) MediaService.startForAiKeepAlive(this)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipActionReceiver) }
        hideCustomView()
        vm.tabs.onActivityDestroyed()
        permissionWaiter?.complete(emptyMap())
        permissionWaiter = null
        fileCallback?.onReceiveValue(null)
        fileCallback = null
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        vm.tabs.onTrimMemory(level)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (customView != null || (vm.mediaPlayer.isActive && vm.mediaPlayer.isVideo && vm.mediaPlayer.isPlaying)) {
            enterPipNow()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        val wasInPip = vm.isInPipMode
        vm.isInPipMode = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            pipClosedPending = false
            updatePipParams()
        } else if (wasInPip) {
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                pipClosedPending = true
            }
        }
    }

    private fun closePipPlaybackCompletely() {
        if (vm.mediaPlayer.isActive) {
            vm.mediaPlayer.stopAndRelease()
        }
        if (customView != null) {
            vm.tabs.selected?.webView?.evaluateJavascript(
                "document.querySelectorAll('video,audio').forEach(function(m){m.pause();m.currentTime=0;})",
                null,
            )
            hideCustomView()
        }
        MediaService.stop(this)
    }

    private fun buildPipParams(): PictureInPictureParams {
        val w = vm.mediaPlayer.videoWidth.coerceAtLeast(1)
        val h = vm.mediaPlayer.videoHeight.coerceAtLeast(1)
        val ratio = (w.toFloat() / h.toFloat()).coerceIn(0.42f, 2.39f)
        val rational = if (ratio >= 1f) Rational((ratio * 100).toInt(), 100) else Rational(100, (100 / ratio).toInt())

        val isWebCustomPip = customView != null && !vm.mediaPlayer.isActive
        val playing = if (isWebCustomPip) pipWebPlaying else vm.mediaPlayer.isPlaying
        val playIcon = Icon.createWithResource(this, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
        val playLabel = if (playing) "Pausar" else "Reproducir"
        val playPending = PendingIntent.getBroadcast(
            this, 101, Intent(ACTION_PIP_TOGGLE_PLAY).setPackage(packageName), PendingIntent.FLAG_IMMUTABLE,
        )

        val muted = if (isWebCustomPip) pipWebMuted else vm.mediaPlayer.isMuted
        val muteIcon = Icon.createWithResource(this, if (muted) android.R.drawable.ic_lock_silent_mode else android.R.drawable.ic_lock_silent_mode_off)
        val muteLabel = if (muted) "Activar sonido" else "Silenciar"
        val mutePending = PendingIntent.getBroadcast(
            this, 102, Intent(ACTION_PIP_TOGGLE_MUTE).setPackage(packageName), PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(rational)
            .setActions(
                listOf(
                    RemoteAction(muteIcon, muteLabel, muteLabel, mutePending),
                    RemoteAction(playIcon, playLabel, playLabel, playPending),
                )
            )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun updatePipParams() {
        runCatching { setPictureInPictureParams(buildPipParams()) }
    }

    fun enterPipNow() {
        if (customView != null && !vm.mediaPlayer.isActive) {
            pipWebPlaying = true
            pipWebMuted = false
            vm.tabs.selected?.webView?.evaluateJavascript(
                "if(window.__eddyMuteHook){clearInterval(window.__eddyMuteHook);window.__eddyMuteHook=null;}document.querySelectorAll('video,audio').forEach(function(m){m.muted=false;m.volume=1.0;})",
                null,
            )
        }
        runCatching { enterPictureInPictureMode(buildPipParams()) }
    }

    private suspend fun handleEffect(effect: UiEffect) {
        when (effect) {
            is UiEffect.ChooseFile -> launchFileChooser(effect)
            is UiEffect.RequestPermissions -> {
                val waiter = CompletableDeferred<Map<String, Boolean>>()
                permissionWaiter = waiter
                permissionLauncher.launch(effect.permissions.toTypedArray())
                effect.result.complete(waiter.await())
            }
            is UiEffect.ShowCustomView -> showCustomView(effect.view, effect.callback)
            UiEffect.HideCustomView -> hideCustomView()
            is UiEffect.Launch -> try {
                startActivity(effect.intent)
                effect.onSuccess?.invoke()
            } catch (_: ActivityNotFoundException) {
                effect.onFailure?.invoke() ?: vm.snackbar(str(R.string.no_app_can_open_this))
            } catch (_: SecurityException) {
                effect.onFailure?.invoke() ?: vm.snackbar(str(R.string.could_not_open_this))
            }
            is UiEffect.Print -> try {
                getSystemService(PrintManager::class.java)
                    .print(effect.jobName, effect.adapter, PrintAttributes.Builder().build())
            } catch (_: Exception) {
                vm.snackbar(str(R.string.could_not_print_this_page))
            }
            is UiEffect.OpenFile -> try {
                startActivity(
                    Intent(Intent.ACTION_VIEW).setDataAndTypeAndNormalize(Uri.parse(effect.uri), effect.mime.ifBlank { "*/*" })
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                )
            } catch (_: Exception) {
                vm.snackbar(str(R.string.no_app_can_open_this_file_or_it_was_move))
            }
        }
    }

    private suspend fun launchFileChooser(effect: UiEffect.ChooseFile) {
        fileCallback?.onReceiveValue(null)
        fileCallback = effect.callback
        val params = effect.params
        val accepts = params.acceptTypes.joinToString(",")
        val wantsPhoto = accepts.isBlank() || "image" in accepts || "*/*" in accepts
        val wantsVideo = "video" in accepts
        var cameraAllowed = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        // A site that explicitly asks for camera capture justifies the permission prompt; a plain upload does not.
        if (!cameraAllowed && params.isCaptureEnabled && (wantsPhoto || wantsVideo)) {
            val waiter = CompletableDeferred<Map<String, Boolean>>()
            permissionWaiter = waiter
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
            cameraAllowed = waiter.await()[Manifest.permission.CAMERA] == true
        }
        val extra = mutableListOf<Intent>()
        var hasCameraIntent = false
        if (cameraAllowed && wantsPhoto && !wantsVideo) {
            val dir = File(cacheDir, "capture").apply { mkdirs() }
            // Photos already handed to a page are not needed once a day has passed; incognito captures included.
            dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
            val file = File(dir, "IMG_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
            cameraUri = uri
            extra += Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            hasCameraIntent = true
        }
        if (cameraAllowed && wantsVideo) {
            extra += Intent(MediaStore.ACTION_VIDEO_CAPTURE)
            hasCameraIntent = true
        }
        val maxPick = if (android.os.Build.VERSION.SDK_INT >= 33) MediaStore.getPickImagesMaxLimit() else 100
        val openDoc = filePickerIntent(Intent.ACTION_OPEN_DOCUMENT, params)
        extra += openDoc
        if (wantsPhoto) {
            extra += Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI).apply {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                if (android.os.Build.VERSION.SDK_INT >= 33) putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, maxPick)
            }
        }
        if (wantsVideo) {
            extra += Intent(Intent.ACTION_PICK, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).apply {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                if (android.os.Build.VERSION.SDK_INT >= 33) putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, maxPick)
            }
        }
        val getContent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = if (wantsPhoto && !wantsVideo && accepts.contains("image") && !accepts.contains("*/*")) "image/*" else "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            if (android.os.Build.VERSION.SDK_INT >= 33) putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, maxPick)
        }
        val preferSystemDoc = !params.isCaptureEnabled && (accepts.isBlank() || "*/*" in accepts || ("image" !in accepts && "video" !in accepts))
        val intent = when {
            params.isCaptureEnabled && hasCameraIntent -> extra.first()
            preferSystemDoc -> openDoc
            else -> Intent.createChooser(getContent, params.title ?: str(R.string.choose_file))
                .putExtra(Intent.EXTRA_INITIAL_INTENTS, extra.toTypedArray())
        }
        try {
            fileLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            fileCallback?.onReceiveValue(null)
            fileCallback = null
        }
    }

    /**
     * Builds both ACTION_OPEN_DOCUMENT (system picker) and ACTION_GET_CONTENT (third-party file managers)
     * so installed file explorers appear alongside the native document picker.
     */
    private fun filePickerIntent(action: String, params: WebChromeClient.FileChooserParams): Intent {
        val types = params.acceptTypes.flatMap { it.split(',') }.map { it.trim().lowercase() }.mapNotNull { t ->
            when {
                t.isEmpty() -> null
                t.contains('/') -> t
                t.startsWith('.') -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(t.removePrefix("."))
                else -> null
            }
        }.distinct()
        return Intent(action).addCategory(Intent.CATEGORY_OPENABLE).apply {
            type = types.singleOrNull() ?: "*/*"
            if (types.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
    }

    private fun showCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (customView != null) { callback.onCustomViewHidden(); return }
        customView = view
        customViewCallback = callback
        (window.decorView as FrameLayout).addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun hideCustomView() {
        val view = customView ?: return
        (window.decorView as FrameLayout).removeView(view)
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Leaving a full-screen video keeps the bars hidden if Eddy itself is in full screen.
        applySystemBars()
        vm.onCustomViewClosed()
    }

    private fun applySystemBars() = WindowCompat.getInsetsController(window, window.decorView).run {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (vm.fullscreen) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
    }
}
