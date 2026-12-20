package com.myreader.app.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.MediaStyleNotificationHelper
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.myreader.app.MainActivity
import com.myreader.app.R

/**
 * TTS 재생 상태와 MediaSessionService 간의 경량 브릿지.
 * 화면 꺼짐 백그라운드 재생 및 블루투스 이어폰/알림창 제어를 중계합니다.
 */
object ReaderMediaBridge {
    @Volatile
    var onPlay: (() -> Unit)? = null

    @Volatile
    var onPause: (() -> Unit)? = null

    @Volatile
    var onNext: (() -> Unit)? = null

    @Volatile
    var onPrevious: (() -> Unit)? = null

    @Volatile
    var currentTitle: String = "글숨"

    @Volatile
    var currentSubtitle: String = "논문 낭독 중"

    @Volatile
    var isPlaying: Boolean = false

    @Volatile
    var isServiceRunning: Boolean = false

    @Volatile
    private var stateListener: (() -> Unit)? = null

    fun setStateListener(listener: (() -> Unit)?) {
        stateListener = listener
    }

    fun updateState(title: String, subtitle: String, playing: Boolean) {
        currentTitle = title
        currentSubtitle = subtitle
        isPlaying = playing
        stateListener?.invoke()
    }

    fun startServiceIfNeeded(context: Context) {
        if (!isPlaying || isServiceRunning) return
        val intent = Intent(context, ReaderMediaService::class.java)
        runCatching {
            ContextCompat.startForegroundService(context, intent)
        }
    }
}

@OptIn(UnstableApi::class)
class ReaderMediaService : MediaSessionService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaSession: MediaSession? = null
    private var player: TtsMediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isForegroundActive: Boolean = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Geulsum::TtsWakeLock").apply {
            setReferenceCounted(false)
        }
        val ttsPlayer = TtsMediaPlayer(Looper.getMainLooper())
        player = ttsPlayer
        mediaSession = MediaSession.Builder(this, ttsPlayer).build()
        ReaderMediaBridge.isServiceRunning = true
        ReaderMediaBridge.setStateListener {
            mainHandler.post {
                syncWakeLock(ReaderMediaBridge.isPlaying)
                ttsPlayer.notifyBridgeChanged()
                updateNotificationSafe()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android 8~15의 startForegroundService() 5초 계약을 100% 보장하기 위해 즉시 호출
        ensureForegroundStarted()

        when (intent?.action) {
            ACTION_PREVIOUS -> ReaderMediaBridge.onPrevious?.invoke()
            ACTION_TOGGLE_PLAY_PAUSE -> {
                if (ReaderMediaBridge.isPlaying) {
                    ReaderMediaBridge.onPause?.invoke()
                } else {
                    ReaderMediaBridge.onPlay?.invoke()
                }
            }
            ACTION_NEXT -> ReaderMediaBridge.onNext?.invoke()
            ACTION_STOP -> {
                ReaderMediaBridge.onPause?.invoke()
                stopSelfSafe()
                return START_NOT_STICKY
            }
        }

        if (!ReaderMediaBridge.isPlaying) {
            stopSelfSafe()
        } else {
            syncWakeLock(true)
            updateNotificationSafe()
        }
        return START_NOT_STICKY
    }

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        if (startInForegroundRequired || ReaderMediaBridge.isPlaying) {
            ensureForegroundStarted()
        } else {
            updateNotificationSafe()
        }
    }

    private fun ensureForegroundStarted() {
        val notification = buildNotification()
        runCatching {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            isForegroundActive = true
        }.onFailure {
            isForegroundActive = false
        }
    }

    private fun updateNotificationSafe() {
        if (!isForegroundActive) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(NOTIFICATION_ID, buildNotification()) }
    }

    private fun stopSelfSafe() {
        syncWakeLock(false)
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        isForegroundActive = false
        stopSelf()
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "글숨 낭독 재생",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "백그라운드에서 논문을 낭독할 때 표시되는 재생 컨트롤입니다."
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevIntent = Intent(this, ReaderMediaService::class.java).setAction(ACTION_PREVIOUS)
        val prevPendingIntent = PendingIntent.getService(
            this,
            3,
            prevIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIntent = Intent(this, ReaderMediaService::class.java).setAction(ACTION_TOGGLE_PLAY_PAUSE)
        val togglePendingIntent = PendingIntent.getService(
            this,
            1,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nextIntent = Intent(this, ReaderMediaService::class.java).setAction(ACTION_NEXT)
        val nextPendingIntent = PendingIntent.getService(
            this,
            2,
            nextIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleLabel = if (ReaderMediaBridge.isPlaying) "일시정지" else "재생"
        val toggleIcon = if (ReaderMediaBridge.isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }

        val largeIcon = runCatching {
            BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher)
        }.getOrNull()

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setLargeIcon(largeIcon)
            .setContentTitle(ReaderMediaBridge.currentTitle.ifBlank { "글숨" })
            .setContentText(ReaderMediaBridge.currentSubtitle.ifBlank { "논문 낭독 중" })
            .setContentIntent(contentPendingIntent)
            .setOngoing(ReaderMediaBridge.isPlaying)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .addAction(android.R.drawable.ic_media_previous, "이전", prevPendingIntent)
            .addAction(toggleIcon, toggleLabel, togglePendingIntent)
            .addAction(android.R.drawable.ic_media_next, "다음", nextPendingIntent)

        mediaSession?.let { session ->
            builder.setStyle(
                MediaStyleNotificationHelper.MediaStyle(session)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }
        return builder.build()
    }

    private fun syncWakeLock(playing: Boolean) {
        val wl = wakeLock ?: return
        runCatching {
            if (playing) {
                // 최대 30분 안전 타임아웃으로 문장 전환마다 갱신
                wl.acquire(30L * 60L * 1000L)
            } else if (wl.isHeld) {
                wl.release()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        ReaderMediaBridge.isServiceRunning = false
        ReaderMediaBridge.setStateListener(null)
        mainHandler.removeCallbacksAndMessages(null)
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        isForegroundActive = false
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }

    private class TtsMediaPlayer(looper: Looper) : SimpleBasePlayer(looper) {

        fun notifyBridgeChanged() {
            invalidateState()
        }

        override fun getState(): State {
            val commands = Player.Commands.Builder()
                .addAll(
                    COMMAND_PLAY_PAUSE,
                    COMMAND_SEEK_TO_NEXT,
                    COMMAND_SEEK_TO_PREVIOUS,
                    COMMAND_SEEK_FORWARD,
                    COMMAND_SEEK_BACK,
                    COMMAND_STOP,
                    COMMAND_GET_CURRENT_MEDIA_ITEM,
                    COMMAND_GET_METADATA
                )
                .build()

            val mediaItem = MediaItem.Builder()
                .setMediaId("geulsum_tts")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(ReaderMediaBridge.currentTitle)
                        .setArtist(ReaderMediaBridge.currentSubtitle)
                        .build()
                )
                .build()

            return State.Builder()
                .setAvailableCommands(commands)
                .setPlayWhenReady(ReaderMediaBridge.isPlaying, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setPlaybackState(if (ReaderMediaBridge.isPlaying) STATE_READY else STATE_IDLE)
                .setPlaylist(listOf(MediaItemData.Builder("geulsum_tts").setMediaItem(mediaItem).build()))
                .setCurrentMediaItemIndex(0)
                .build()
        }

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            if (playWhenReady) {
                ReaderMediaBridge.onPlay?.invoke()
            } else {
                ReaderMediaBridge.onPause?.invoke()
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleSeek(
            mediaItemIndex: Int,
            positionMs: Long,
            seekCommand: Int
        ): ListenableFuture<*> {
            when (seekCommand) {
                COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_FORWARD -> ReaderMediaBridge.onNext?.invoke()
                COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, COMMAND_SEEK_BACK -> ReaderMediaBridge.onPrevious?.invoke()
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleStop(): ListenableFuture<*> {
            ReaderMediaBridge.onPause?.invoke()
            return Futures.immediateVoidFuture()
        }
    }

    companion object {
        private const val CHANNEL_ID = "geulsum_playback"
        private const val NOTIFICATION_ID = 2001
        private const val ACTION_PREVIOUS = "com.myreader.app.action.PREVIOUS"
        private const val ACTION_TOGGLE_PLAY_PAUSE = "com.myreader.app.action.TOGGLE_PLAY_PAUSE"
        private const val ACTION_NEXT = "com.myreader.app.action.NEXT"
        private const val ACTION_STOP = "com.myreader.app.action.STOP"
    }
}
