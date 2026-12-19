package com.myreader.app.tts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/**
 * 전화 수신, 타 앱/웹 브라우저 스피커(오디오) 사용, 음성 녹음, 이어폰 분리를 감지해
 * 낭독을 즉시 일시 정지시키는 3중 오디오 충돌 감지 컨트롤러 (별도 위험 권한 불필요).
 */
class PlaybackAudioFocusController(
    context: Context,
    private val isAppPlaybackActive: () -> Boolean,
    private val isMediaPlayerCurrentlyPlaying: () -> Boolean,
    private val onExternalAudioInterrupt: (reasonMessage: String) -> Unit
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    val speechAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private var hasFocus: Boolean = false
    private var monitoringRegistered: Boolean = false
    private var noisyReceiverRegistered: Boolean = false

    @Volatile
    private var ignoreExternalCallbacksUntilMs: Long = 0L

    private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                hasFocus = false
                if (isAppPlaybackActive()) {
                    mainHandler.post {
                        onExternalAudioInterrupt("다른 앱 오디오 또는 통화가 감지되어 낭독을 일시 정지했습니다.")
                    }
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
            }
        }
    }

    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(speechAudioAttributes)
        .setAcceptsDelayedFocusGain(false)
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener(focusListener, mainHandler)
        .build()

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && isAppPlaybackActive()) {
                onExternalAudioInterrupt("이어폰 연결이 해제되어 낭독을 일시 정지했습니다.")
            }
        }
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
            if (!isAppPlaybackActive()) return
            if (System.currentTimeMillis() < ignoreExternalCallbacksUntilMs) return

            val activeCount = configs.count { cfg ->
                val usage = cfg.audioAttributes.usage
                usage in MONITORED_USAGES
            }

            // 우리 앱이 MediaPlayer로 재생 중이면 최소 1개는 우리 스트림.
            // 외부 스트림이 추가(>= 2)되거나, 준비 중일 때 외부 스트림이 감지(>= 1)되면 일시정지.
            val threshold = if (isMediaPlayerCurrentlyPlaying()) 2 else 1
            if (activeCount >= threshold) {
                // 시스템 TTS 엔진(타 프로세스)이 재생 중일 때는 별도 오디오 스트림 1개를 생성하므로
                // 2 이상일 때만 외부 충돌로 간주한다.
                onExternalAudioInterrupt("다른 앱 또는 웹 브라우저의 오디오 재생이 감지되어 낭독을 일시 정지했습니다.")
            }
        }
    }

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
            if (!isAppPlaybackActive()) return
            if (System.currentTimeMillis() < ignoreExternalCallbacksUntilMs) return
            if (configs.isNotEmpty()) {
                onExternalAudioInterrupt("음성 녹음 또는 통화가 감지되어 낭독을 일시 정지했습니다.")
            }
        }
    }

    private val modeChangedListener: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        AudioManager.OnModeChangedListener { mode ->
            if (!isAppPlaybackActive()) return@OnModeChangedListener
            if (mode == AudioManager.MODE_RINGTONE ||
                mode == AudioManager.MODE_IN_CALL ||
                mode == AudioManager.MODE_IN_COMMUNICATION
            ) {
                onExternalAudioInterrupt("전화 수신 또는 통화가 감지되어 낭독을 일시 정지했습니다.")
            }
        }
    } else {
        null
    }

    fun requestFocusAndStartMonitoring(): Boolean {
        val currentMode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        if (currentMode == AudioManager.MODE_RINGTONE ||
            currentMode == AudioManager.MODE_IN_CALL ||
            currentMode == AudioManager.MODE_IN_COMMUNICATION
        ) {
            onExternalAudioInterrupt("통화 중에는 낭독을 시작할 수 없습니다.")
            return false
        }

        val result = runCatching {
            audioManager.requestAudioFocus(focusRequest)
        }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)

        hasFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        if (!hasFocus) {
            onExternalAudioInterrupt("다른 앱이 오디오를 사용 중이어서 낭독을 일시 정지했습니다.")
            return false
        }

        // 우리 앱 재생 시작 직후 시스템 콜백 반영 지연을 감안해 잠시 유예
        ignoreExternalCallbacksUntilMs = System.currentTimeMillis() + 650L
        registerMonitoring()
        return true
    }

    fun abandonFocusAndStopMonitoring() {
        unregisterMonitoring()
        if (hasFocus) {
            runCatching { audioManager.abandonAudioFocusRequest(focusRequest) }
            hasFocus = false
        }
    }

    fun notifySelfPlaybackTransition() {
        ignoreExternalCallbacksUntilMs = System.currentTimeMillis() + 400L
    }

    private fun registerMonitoring() {
        if (!noisyReceiverRegistered) {
            runCatching {
                ContextCompat.registerReceiver(
                    appContext,
                    noisyReceiver,
                    IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                noisyReceiverRegistered = true
            }
        }
        if (!monitoringRegistered) {
            runCatching {
                audioManager.registerAudioPlaybackCallback(playbackCallback, mainHandler)
                audioManager.registerAudioRecordingCallback(recordingCallback, mainHandler)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val listener = modeChangedListener as? AudioManager.OnModeChangedListener
                    if (listener != null) {
                        audioManager.addOnModeChangedListener(appContext.mainExecutor, listener)
                    }
                }
                monitoringRegistered = true
            }
        }
    }

    private fun unregisterMonitoring() {
        if (noisyReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(noisyReceiver) }
            noisyReceiverRegistered = false
        }
        if (monitoringRegistered) {
            runCatching { audioManager.unregisterAudioPlaybackCallback(playbackCallback) }
            runCatching { audioManager.unregisterAudioRecordingCallback(recordingCallback) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val listener = modeChangedListener as? AudioManager.OnModeChangedListener
                if (listener != null) {
                    runCatching { audioManager.removeOnModeChangedListener(listener) }
                }
            }
            monitoringRegistered = false
        }
    }

    companion object {
        // 키보드 터치음(USAGE_ASSISTANCE_SONIFICATION), 일반 메시지 알림(USAGE_NOTIFICATION)은 제외하여 오탐 방지
        private val MONITORED_USAGES = setOf(
            AudioAttributes.USAGE_MEDIA,
            AudioAttributes.USAGE_GAME,
            AudioAttributes.USAGE_VOICE_COMMUNICATION,
            AudioAttributes.USAGE_ASSISTANT,
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE,
            AudioAttributes.USAGE_ALARM,
            AudioAttributes.USAGE_NOTIFICATION_RINGTONE,
            AudioAttributes.USAGE_UNKNOWN
        )
    }
}
