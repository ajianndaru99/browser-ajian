package id.ajian.browser

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

class MediaPlaybackService : Service() {
    companion object {
        private const val CHANNEL_ID = "browseran_media_v2"
        private const val STATUS_CHANNEL_ID = "browseran_status_v1"
        private const val NOTIF_ID = 7001
        private const val STATUS_NOTIF_ID = 7002

        const val ACTION_UPDATE = "id.ajian.browser.action.UPDATE"
        const val ACTION_STOP = "id.ajian.browser.action.STOP"
        const val ACTION_PLAY_PAUSE = "id.ajian.browser.action.PLAY_PAUSE"
        const val ACTION_PREV = "id.ajian.browser.action.PREV"
        const val ACTION_NEXT = "id.ajian.browser.action.NEXT"

        const val EXTRA_TITLE = "title"
        const val EXTRA_SUBTITLE = "subtitle"
        const val EXTRA_PLAYING = "playing"
        const val EXTRA_POSITION = "position"
        const val EXTRA_DURATION = "duration"

        var onCommand: ((cmd: String, seekMs: Long) -> Unit)? = null
        @Volatile var isRunning = false
            private set

        fun update(
            ctx: Context,
            title: String,
            subtitle: String,
            playing: Boolean,
            positionMs: Long,
            durationMs: Long
        ) {
            val intent = Intent(ctx, MediaPlaybackService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SUBTITLE, subtitle)
                putExtra(EXTRA_PLAYING, playing)
                putExtra(EXTRA_POSITION, positionMs)
                putExtra(EXTRA_DURATION, durationMs)
            }
            try {
                if (!isRunning) {
                    if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(intent)
                    else ctx.startService(intent)
                } else {
                    ctx.startService(intent)
                }
            } catch (_: Exception) {
                // Ditolak oleh kebijakan background OS
            }
        }

        fun stop(ctx: Context) {
            if (!isRunning) return
            try {
                ctx.stopService(Intent(ctx, MediaPlaybackService::class.java))
            } catch (_: Exception) {}
        }
    }

    private lateinit var session: MediaSession
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastTitle = "Browseran"
    private var lastSubtitle = "Pemutaran background"
    private var lastPlaying = false
    private var lastPosition = 0L
    private var lastDuration = -1L

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createChannel()
        session = MediaSession(this, "BrowseranMedia").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { onCommand?.invoke("play", 0L) }
                override fun onPause() { onCommand?.invoke("pause", 0L) }
                override fun onRewind() { onCommand?.invoke("prev", 0L) }
                override fun onFastForward() { onCommand?.invoke("next", 0L) }
                override fun onSkipToPrevious() { onCommand?.invoke("prev", 0L) }
                override fun onSkipToNext() { onCommand?.invoke("next", 0L) }
                override fun onSeekTo(pos: Long) { onCommand?.invoke("seek_to", pos) }
                override fun onStop() {
                    onCommand?.invoke("stop", 0L)
                    shutdown()
                }
            })
            isActive = true
        }
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Browseran::MediaWakeLock")?.apply {
            setReferenceCounted(false)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                onCommand?.invoke("stop", 0L)
                shutdown()
                return START_NOT_STICKY
            }
            ACTION_PLAY_PAUSE -> {
                onCommand?.invoke(if (lastPlaying) "pause" else "play", 0L)
                return START_NOT_STICKY
            }
            ACTION_PREV -> {
                onCommand?.invoke("prev", 0L)
                return START_NOT_STICKY
            }
            ACTION_NEXT -> {
                onCommand?.invoke("next", 0L)
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                lastTitle = intent.getStringExtra(EXTRA_TITLE)?.ifBlank { "Browseran" } ?: "Browseran"
                lastSubtitle = intent.getStringExtra(EXTRA_SUBTITLE)?.ifBlank { "Media" } ?: "Media"
                lastPlaying = intent.getBooleanExtra(EXTRA_PLAYING, false)
                lastPosition = intent.getLongExtra(EXTRA_POSITION, 0L).coerceAtLeast(0L)
                lastDuration = intent.getLongExtra(EXTRA_DURATION, -1L)
                updateWakeLock(lastPlaying)
                updateSession()
                showNotification()
            }
        }
        return START_NOT_STICKY
    }

    private fun updateWakeLock(playing: Boolean) {
        val wl = wakeLock ?: return
        try {
            if (playing && !wl.isHeld) {
                wl.acquire(4 * 60 * 60 * 1000L) // Batas aman 4 jam
            } else if (!playing && wl.isHeld) {
                wl.release()
            }
        } catch (_: Exception) {}
    }

    private fun updateSession() {
        val meta = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, lastTitle)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, lastSubtitle)
            .apply {
                if (lastDuration > 0L) putLong(MediaMetadata.METADATA_KEY_DURATION, lastDuration)
            }
            .build()
        session.setMetadata(meta)

        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_FAST_FORWARD or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP

        val state = PlaybackState.Builder()
            .setActions(actions)
            .setState(
                if (lastPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                lastPosition,
                if (lastPlaying) 1.0f else 0f
            )
            .build()
        session.setPlaybackState(state)
    }

    private fun actionPendingIntent(action: String, reqCode: Int): PendingIntent {
        val i = Intent(this, MediaPlaybackService::class.java).apply { this.action = action }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getService(this, reqCode, i, flags)
    }

    private fun showNotification() {
        val openApp = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this,
            10,
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val playPauseIcon = if (lastPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val playPauseLabel = if (lastPlaying) "Jeda" else "Putar"

        val notif = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_media_notif)
            .setContentTitle(lastTitle)
            .setContentText(lastSubtitle)
            .setContentIntent(contentPi)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOngoing(lastPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_previous, "Sebelumnya", actionPendingIntent(ACTION_PREV, 1)).build())
            .addAction(Notification.Action.Builder(playPauseIcon, playPauseLabel, actionPendingIntent(ACTION_PLAY_PAUSE, 2)).build())
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_next, "Berikutnya", actionPendingIntent(ACTION_NEXT, 3)).build())
            .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "Stop", actionPendingIntent(ACTION_STOP, 4)).build())
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()

        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (_: Exception) {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.notify(NOTIF_ID, notif)
        }

        // Notifikasi indikator ringan (tanpa MediaStyle) agar ikon selalu tampil di header status bar saat aktif memutar
        val nm = getSystemService(NotificationManager::class.java)
        if (lastPlaying) {
            val statusNotif = Notification.Builder(this, STATUS_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_media_notif)
                .setContentTitle("Browseran berjalan")
                .setContentText(lastTitle)
                .setContentIntent(contentPi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .build()
            nm?.notify(STATUS_NOTIF_ID, statusNotif)
        } else {
            nm?.cancel(STATUS_NOTIF_ID)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Pemutaran Media",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Kontrol audio & progress video di lock screen dan panel notifikasi"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val statusChannel = NotificationChannel(
                STATUS_CHANNEL_ID,
                "Ikon Status Aktif",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Menampilkan ikon Browseran di header status bar saat audio berjalan"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
            nm?.createNotificationChannel(channel)
            nm?.createNotificationChannel(statusChannel)
        }
    }

    private fun shutdown() {
        updateWakeLock(false)
        getSystemService(NotificationManager::class.java)?.cancel(STATUS_NOTIF_ID)
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        updateWakeLock(false)
        getSystemService(NotificationManager::class.java)?.cancel(STATUS_NOTIF_ID)
        try { session.isActive = false; session.release() } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
