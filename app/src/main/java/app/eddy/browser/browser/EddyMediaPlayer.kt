package app.eddy.browser.browser

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory

class EddyMediaPlayer(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var exoPlayer: ExoPlayer? = null
    private var onFallbackToTab: ((String) -> Unit)? = null
    private var primaryUri: Uri? = null
    private var secondaryUri: Uri? = null
    private var startedAtMs: Long = 0L
    var currentTabId: String? = null
        private set

    var isActive by mutableStateOf(false)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isVideo by mutableStateOf(false)
        private set
    var videoWidth by mutableStateOf(16)
        private set
    var videoHeight by mutableStateOf(9)
        private set
    var title by mutableStateOf("")
        private set
    var mediaUrl by mutableStateOf("")
        private set
    var speed by mutableFloatStateOf(1.0f)
        private set
    var isMuted by mutableStateOf(false)
        private set

    val playerOrNull: ExoPlayer? get() = exoPlayer
    private var activeTextureView: android.view.TextureView? = null

    fun attachTextureView(tv: android.view.TextureView) {
        if (activeTextureView !== tv) {
            activeTextureView = tv
            exoPlayer?.setVideoTextureView(tv)
        }
    }

    fun detachTextureView(tv: android.view.TextureView) {
        if (activeTextureView === tv) {
            activeTextureView = null
            exoPlayer?.clearVideoTextureView(tv)
        }
    }

    private val httpFactory = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)

    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val appSettings = runCatching { (context.applicationContext as app.eddy.browser.EddyApp).container.settings.value }.getOrNull()
        val fastStart = appSettings?.fastMediaStartup ?: true
        val batteryOpt = appSettings?.batteryOptimization ?: true
        val loadControl = if (fastStart) {
            androidx.media3.exoplayer.DefaultLoadControl.Builder()
                .setBufferDurationsMs(12_000, 30_000, 1_500, 2_500)
                .build()
        } else {
            androidx.media3.exoplayer.DefaultLoadControl()
        }
        return ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build().also { p ->
                p.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                        if (batteryOpt) {
                            p.setWakeMode(if (playing) C.WAKE_MODE_NETWORK else C.WAKE_MODE_NONE)
                        }
                        if (playing) MediaService.start(context)
                    }
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_ENDED) isPlaying = false
                    }
                    override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                        val hasVideo = tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
                        if (hasVideo) {
                            isVideo = true
                        } else if (tracks.groups.isNotEmpty() && secondaryUri != null) {
                            isVideo = false
                        }
                    }
                    override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                        if (videoSize.width > 0 && videoSize.height > 0) {
                            isVideo = true
                            videoWidth = videoSize.width
                            videoHeight = videoSize.height
                        }
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        val tabId = currentTabId
                        val fallback = onFallbackToTab
                        stopAndRelease()
                        if (tabId != null) fallback?.invoke(tabId)
                    }
                })
                exoPlayer = p
            }
    }

    fun play(
        uri: Uri,
        displayTitle: String,
        tabId: String? = null,
        likelyVideo: Boolean = false,
        audioUri: Uri? = null,
        headers: Map<String, String> = emptyMap(),
        onErrorFallback: ((String) -> Unit)? = null,
    ) {
        mainHandler.post {
            currentTabId = tabId
            onFallbackToTab = onErrorFallback
            primaryUri = uri
            secondaryUri = audioUri
            startedAtMs = android.os.SystemClock.elapsedRealtime()
            mediaUrl = uri.toString()
            title = displayTitle.ifBlank { uri.lastPathSegment ?: "Media" }
            isVideo = likelyVideo
            isActive = true
            headers["User-Agent"]?.let { httpFactory.setUserAgent(it) }
            val extraHeaders = headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
            httpFactory.setDefaultRequestProperties(extraHeaders)
            val p = ensurePlayer()
            val meta = MediaMetadata.Builder().setTitle(title).build()
            val videoItem = MediaItem.Builder().setUri(uri).setMediaMetadata(meta).build()
            if (audioUri != null) {
                val dsFactory = DefaultDataSource.Factory(context, httpFactory)
                val msFactory = DefaultMediaSourceFactory(dsFactory)
                val videoSource = msFactory.createMediaSource(videoItem)
                val audioSource = msFactory.createMediaSource(MediaItem.fromUri(audioUri))
                p.setMediaSource(androidx.media3.exoplayer.source.MergingMediaSource(videoSource, audioSource))
            } else {
                p.setMediaItem(videoItem)
            }
            p.volume = if (isMuted) 0f else 1f
            p.setPlaybackSpeed(speed)
            p.prepare()
            p.playWhenReady = true
            MediaService.start(context)
        }
    }

    fun attachSecondaryTrack(uri: Uri, headers: Map<String, String> = emptyMap()) {
        mainHandler.post {
            val first = primaryUri ?: return@post
            if (!isActive || secondaryUri != null) return@post
            if (first.toString() == uri.toString()) return@post
            if (android.os.SystemClock.elapsedRealtime() - startedAtMs > 5_000L) return@post
            secondaryUri = uri
            isVideo = true
            headers["User-Agent"]?.let { httpFactory.setUserAgent(it) }
            val extraHeaders = headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
            if (extraHeaders.isNotEmpty()) httpFactory.setDefaultRequestProperties(extraHeaders)
            val p = ensurePlayer()
            val pos = p.currentPosition.coerceAtLeast(0L)
            val meta = MediaMetadata.Builder().setTitle(title).build()
            val dsFactory = DefaultDataSource.Factory(context, httpFactory)
            val msFactory = DefaultMediaSourceFactory(dsFactory)
            val source1 = msFactory.createMediaSource(MediaItem.Builder().setUri(first).setMediaMetadata(meta).build())
            val source2 = msFactory.createMediaSource(MediaItem.fromUri(uri))
            p.setMediaSource(androidx.media3.exoplayer.source.MergingMediaSource(source1, source2))
            p.volume = if (isMuted) 0f else 1f
            p.setPlaybackSpeed(speed)
            p.prepare()
            if (pos > 0L) p.seekTo(pos)
            p.playWhenReady = true
        }
    }

    fun togglePlayPause() {
        val p = exoPlayer ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun toggleMute() {
        isMuted = !isMuted
        exoPlayer?.volume = if (isMuted) 0f else 1f
    }

    fun pause() { exoPlayer?.pause() }

    fun cycleSpeed() {
        val next = when {
            speed < 1.25f -> 1.5f
            speed < 1.75f -> 2.0f
            else -> 1.0f
        }
        setPlaybackSpeed(next)
    }

    fun setPlaybackSpeed(newSpeed: Float) {
        speed = newSpeed
        exoPlayer?.setPlaybackSpeed(newSpeed)
    }

    fun stopAndRelease() {
        mainHandler.post {
            activeTextureView = null
            activeTextureView = null
            exoPlayer?.run { stop(); release() }
            exoPlayer = null
            isActive = false
            isPlaying = false
            isVideo = false
            isMuted = false
            mediaUrl = ""
            title = ""
            primaryUri = null
            secondaryUri = null
            startedAtMs = 0L
            currentTabId = null
            onFallbackToTab = null
            MediaService.stop(context)
        }
    }
}
