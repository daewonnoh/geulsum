package com.myreader.app.tts

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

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
        val intent = Intent(context, ReaderMediaService::class.java)
        runCatching {
            if (isPlaying) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }
    }
}

@OptIn(UnstableApi::class)
class ReaderMediaService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var player: TtsMediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Geulsum::TtsWakeLock").apply {
            setReferenceCounted(false)
        }
        val ttsPlayer = TtsMediaPlayer(Looper.getMainLooper())
        player = ttsPlayer
        mediaSession = MediaSession.Builder(this, ttsPlayer).build()
        ReaderMediaBridge.setStateListener {
            syncWakeLock(ReaderMediaBridge.isPlaying)
            ttsPlayer.notifyBridgeChanged()
        }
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
        ReaderMediaBridge.setStateListener(null)
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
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
}
