package app.eddy.browser.browser

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.eddy.browser.EddyApp
import app.eddy.browser.MainActivity
import app.eddy.browser.R

class MediaService : Service() {
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    private val stopRunnable = Runnable { stopSelf() }
    private val mediaPlayer by lazy { (application as EddyApp).container.mediaPlayer }

    private val callback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) = scheduleStopIfIdle()
    }

    private var aiKeepAliveMode = false

    private fun scheduleStopIfIdle() {
        handler.removeCallbacks(stopRunnable)
        if (!isPlaying(this)) handler.postDelayed(stopRunnable, if (aiKeepAliveMode) AI_KEEPALIVE_MS else IDLE_STOP_MS)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel(this)
        startForeground(NOTIFICATION_ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        when (intent?.action) {
            ACTION_TOGGLE -> {
                if (mediaPlayer.isActive) {
                    mediaPlayer.togglePlayPause()
                    if (mediaPlayer.isPlaying) {
                        startForeground(NOTIFICATION_ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                    } else {
                        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, build())
                    }
                } else { pauseAll?.invoke(); stopSelf() }
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                if (mediaPlayer.isActive) mediaPlayer.pause()
                pauseAll?.invoke(); stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                aiKeepAliveMode = false
                if (mediaPlayer.isActive) mediaPlayer.stopAndRelease()
                pauseAll?.invoke(); stopSelf()
                return START_NOT_STICKY
            }
            ACTION_AI_KEEPALIVE -> {
                aiKeepAliveMode = true
                startForeground(NOTIFICATION_ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                audio.registerAudioPlaybackCallback(callback, handler)
                scheduleStopIfIdle()
                return START_NOT_STICKY
            }
        }
        startForeground(NOTIFICATION_ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        audio.registerAudioPlaybackCallback(callback, handler)
        scheduleStopIfIdle()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(stopRunnable)
        audio.unregisterAudioPlaybackCallback(callback)
        super.onDestroy()
    }

    private fun build(): android.app.Notification {
        val active = mediaPlayer.isActive
        val playing = if (active) mediaPlayer.isPlaying else true
        val contentTitle = when { active && mediaPlayer.title.isNotBlank() -> mediaPlayer.title; aiKeepAliveMode && !isPlaying(this) -> "Chat de IA activo en segundo plano"; else -> getString(R.string.media_playing) }
        val toggleIcon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val toggleLabel = if (playing) getString(R.string.media_pause) else "Reproducir"
        val toggleAction = if (active) ACTION_TOGGLE else ACTION_PAUSE

        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(if (playing) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause)
            .setContentTitle(contentTitle)
            .setContentText(if (active) "${mediaPlayer.speed}x · Eddy Media3" else null)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .addAction(
                toggleIcon, toggleLabel,
                PendingIntent.getService(this, 1, Intent(this, MediaService::class.java).setAction(toggleAction), PendingIntent.FLAG_IMMUTABLE),
            )
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (active || aiKeepAliveMode) {
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel, "Cerrar",
                PendingIntent.getService(this, 2, Intent(this, MediaService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE),
            )
        }
        return builder.build()
    }

    companion object {
        private const val CHANNEL = "media"
        private const val NOTIFICATION_ID = 7002
        private const val ACTION_TOGGLE = "app.eddy.browser.TOGGLE_MEDIA"
        private const val ACTION_PAUSE = "app.eddy.browser.PAUSE_MEDIA"
        private const val ACTION_STOP = "app.eddy.browser.STOP_MEDIA"
        private const val ACTION_AI_KEEPALIVE = "app.eddy.browser.AI_KEEPALIVE"
        private const val IDLE_STOP_MS = 15_000L
        private const val AI_KEEPALIVE_MS = 1_800_000L

        @Volatile var pauseAll: (() -> Unit)? = null

        fun createChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.channel_media), NotificationManager.IMPORTANCE_LOW),
            )
        }

        fun isPlaying(context: Context): Boolean {
            val mpActive = runCatching { (context.applicationContext as EddyApp).container.mediaPlayer.isPlaying }.getOrDefault(false)
            if (mpActive) return true
            return context.getSystemService(AudioManager::class.java)
                .let { it.activePlaybackConfigurations.isNotEmpty() && it.isMusicActive }
        }

        fun start(context: Context) = ContextCompat.startForegroundService(context, Intent(context, MediaService::class.java))

        fun startForAiKeepAlive(context: Context) = ContextCompat.startForegroundService(context, Intent(context, MediaService::class.java).setAction(ACTION_AI_KEEPALIVE))

        fun stop(context: Context) = context.stopService(Intent(context, MediaService::class.java))
    }
}
