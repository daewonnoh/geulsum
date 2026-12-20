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
    private val onExternalAudioInterrupt: (reasonMessage: String) -> Unit,
    private val onTransientPause: (reasonMessage: String, isCall: Boolean) -> Unit = { msg, _ -> onExternalAudioInterrupt(msg) },
    private val onTransientResume: (delayMs: Long) -> Unit = {}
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
    private var awaitingTransientResume: Boolean = false
    private var awaitingCallResume: Boolean = false

    @Volatile
    private var ignoreExternalCallbacksUntilMs: Long = 0L

    @Volatile
    private var baselinePlaybackCount: Int = 0

    @Volatile
    private var baselineRecordingCount: Int = 0

    private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasFocus = false
                awaitingTransientResume = false
                awaitingCallResume = false
                if (isAppPlaybackActive()) {
                    mainHandler.post {
                        onExternalAudioInterrupt("다른 앱 오디오가 감지되어 낭독을 일시 정지했습니다.")
                    }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasFocus = false
                if (isAppPlaybackActive() || awaitingTransientResume) {
                    awaitingTransientResume = true
                    val isCall = isInCallMode()
                    if (isCall) awaitingCallResume = true
                    val msg = if (isCall) {
                        "전화 수신 또는 통화가 끝나면 자동으로 이어서 읽습니다."
                    } else {
                        "일시적인 알림/오디오가 끝나면 자동으로 이어서 읽습니다."
                    }
                    mainHandler.post {
                        onTransientPause(msg, isCall)
                    }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                hasFocus = false
                if (isAppPlaybackActive() || awaitingTransientResume) {
                    awaitingTransientResume = true
                    mainHandler.post {
                        onTransientPause("알림음이 끝나면 자동으로 이어서 읽습니다.", false)
                    }
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                if (awaitingTransientResume) {
                    val delayMs = if (awaitingCallResume) 1500L else 350L
                    awaitingTransientResume = false
                    awaitingCallResume = false
                    ignoreExternalCallbacksUntilMs = System.currentTimeMillis() + 900L
                    mainHandler.post {
                        onTransientResume(delayMs)
                    }
                }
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

            val activeCount = configs.count { cfg ->
                val usage = cfg.audioAttributes.usage
                usage in MONITORED_USAGES
            }

            // 유예 구간 동안은 우리 앱 자신의 TTS/MediaPlayer 및 기존 스트림 개수를 기준선으로 학습
            if (System.currentTimeMillis() < ignoreExternalCallbacksUntilMs) {
                baselinePlaybackCount = activeCount
                return
            }

            // 기준선보다 새로운 외부 오디오 스트림이 추가된 경우에만 일시정지 (자가 오탐 방지)
            val threshold = if (isMediaPlayerCurrentlyPlaying()) {
                baselinePlaybackCount.coerceAtLeast(1) + 1
            } else {
                baselinePlaybackCount.coerceAtLeast(1) + 1
            }
            if (activeCount >= threshold) {
                onExternalAudioInterrupt("다른 앱 또는 웹 브라우저의 오디오 재생이 감지되어 낭독을 일시 정지했습니다.")
            } else if (activeCount < baselinePlaybackCount) {
                baselinePlaybackCount = activeCount
            }
        }
    }

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
            if (!isAppPlaybackActive()) return
            if (System.currentTimeMillis() < ignoreExternalCallbacksUntilMs) {
                baselineRecordingCount = configs.size
                return
            }
            if (configs.size > baselineRecordingCount) {
                onExternalAudioInterrupt("음성 녹음 또는 통화가 감지되어 낭독을 일시 정지했습니다.")
            } else if (configs.size < baselineRecordingCount) {
                baselineRecordingCount = configs.size
            }
        }
    }

    private val modeChangedListener: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        AudioManager.OnModeChangedListener { mode ->
            val inCall = mode == AudioManager.MODE_RINGTONE ||
                mode == AudioManager.MODE_IN_CALL ||
                mode == AudioManager.MODE_IN_COMMUNICATION
            if (inCall) {
                if (isAppPlaybackActive() || awaitingTransientResume) {
                    awaitingTransientResume = true
                    awaitingCallResume = true
                    onTransientPause("전화 수신 또는 통화가 끝나면 자동으로 이어서 읽습니다.", true)
                }
            } else if (mode == AudioManager.MODE_NORMAL && awaitingCallResume) {
                awaitingTransientResume = false
                awaitingCallResume = false
                ignoreExternalCallbacksUntilMs = System.currentTimeMillis() + 900L
                onTransientResume(1500L)
            }
        }
    } else {
        null
    }

    private fun isInCallMode(): Boolean {
        val currentMode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        return currentMode == AudioManager.MODE_RINGTONE ||
            currentMode == AudioManager.MODE_IN_CALL ||
            currentMode == AudioManager.MODE_IN_COMMUNICATION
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

        // 우리 앱 재생 시작 직후 시스템 콜백 반영 지연을 감안해 잠시 유예하며 기준선 갱신
        baselinePlaybackCount = runCatching {
            audioManager.activePlaybackConfigurations.count { it.audioAttributes.usage in MONITORED_USAGES }
        }.getOrDefault(0)
        baselineRecordingCount = runCatching {
            audioManager.activeRecordingConfigurations.size
        }.getOrDefault(0)
        ignoreExternalCallbacksUntilMs = System.currentTimeMillis() + 900L
        registerMonitoring()
        return true
    }

    fun abandonFocusAndStopMonitoring() {
        awaitingTransientResume = false
        awaitingCallResume = false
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
