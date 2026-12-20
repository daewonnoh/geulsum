package com.myreader.app.tts

import android.content.Context
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Bundle
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.myreader.app.model.FootnoteItem
import com.myreader.app.model.SleepTimerMode
import com.myreader.app.model.SpeechLanguage
import com.myreader.app.model.SpeechSegment
import com.myreader.app.model.TtsEngineInfo
import com.myreader.app.model.TtsSettings
import com.myreader.app.model.VoiceOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

data class PlaybackState(
    val isReady: Boolean = false,
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val currentSegmentIndex: Int = 0,
    val totalSegments: Int = 0,
    val currentWordRange: IntRange? = null,
    val activeFootnote: FootnoteItem? = null,
    val statusMessage: String? = null,
    val activeEnginePackage: String? = null,
    val availableEngines: List<TtsEngineInfo> = emptyList(),
    val koreanVoices: List<VoiceOption> = emptyList(),
    val englishVoices: List<VoiceOption> = emptyList(),
    val sleepTimerMode: SleepTimerMode = SleepTimerMode.OFF,
    val sleepTimerRemainingSec: Int? = null
)

/**
 * 삼성 갤럭시(삼성 TTS + Google TTS 엔진 전환) 및 범용 안드로이드 기기를 지원하는
 * 글숨(Geulsum) TTS 재생 관리자.
 */
class GeulsumTtsManager(
    private val context: Context,
    @Volatile private var onProgressChanged: (segmentIndex: Int, totalSegments: Int) -> Unit = { _, _ -> }
) {
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    fun setProgressListener(listener: (segmentIndex: Int, totalSegments: Int) -> Unit) {
        onProgressChanged = listener
    }

    private var tts: TextToSpeech? = null
    private var voiceMap: Map<String, Voice> = emptyMap()
    private val systemEnginesCache = mutableListOf<TtsEngineInfo>()

    private val edgeClient = EdgeNeuralTtsClient(context.filesDir)
    private val cloudAndCustomClient = CloudAndCustomTtsClient(context.filesDir)
    private val supertonicModelManager = SupertonicModelManager(context.filesDir, SupertonicVariant.V3)
    private val supertonicClient = SupertonicOnnxTtsClient(supertonicModelManager, context.filesDir)
    val supertonicModelState: StateFlow<SupertonicModelState> = supertonicModelManager.state
    private val supertonic2ModelManager = SupertonicModelManager(context.filesDir, SupertonicVariant.V2)
    private val supertonic2Client = SupertonicOnnxTtsClient(supertonic2ModelManager, context.filesDir)
    val supertonic2ModelState: StateFlow<SupertonicModelState> = supertonic2ModelManager.state
    private val edgeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var edgePlayJob: Job? = null
    private var prefetchKey: String? = null
    private var prefetchDeferred: Deferred<Result<File>>? = null
    private var supertonicDownloadJob: Job? = null
    private var supertonic2DownloadJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var reusableMediaPlayer: MediaPlayer? = null
    private var currentPlayingFilePath: String? = null
    private var consecutiveErrorCount: Int = 0
    private var pausedForTransient: Boolean = false
    private var transientResumeJob: Job? = null

    private val audioFocusController = PlaybackAudioFocusController(
        context = context,
        isAppPlaybackActive = { playingFlag },
        isMediaPlayerCurrentlyPlaying = {
            runCatching { reusableMediaPlayer?.isPlaying == true }.getOrDefault(false)
        },
        onExternalAudioInterrupt = { reason ->
            pause(statusMessage = reason)
        },
        onTransientPause = { reason, _ ->
            pauseForTransient(reason)
        },
        onTransientResume = { delayMs ->
            resumeFromTransient(delayMs)
        }
    )

    private var segments: List<SpeechSegment> = emptyList()
    private var footnotes: Map<String, FootnoteItem> = emptyMap()
    private var currentSettings: TtsSettings = TtsSettings()
    private var stopAtReferences: Boolean = true

    @Volatile
    private var playingFlag: Boolean = false

    @Volatile
    private var utteranceNonce: Long = 0L

    private var initialized: Boolean = false

    fun initialize(settings: TtsSettings, stopAtRefs: Boolean) {
        currentSettings = settings
        stopAtReferences = stopAtRefs
        initialized = true
        initTtsEngine(settings.enginePackage)
    }

    fun initializeIfNeeded(settings: TtsSettings, stopAtRefs: Boolean) {
        if (initialized) {
            updateSettings(settings, stopAtRefs)
            return
        }
        initialize(settings, stopAtRefs)
    }

    fun updateSettings(settings: TtsSettings, stopAtRefs: Boolean) {
        val engineChanged = settings.enginePackage != currentSettings.enginePackage
        val voiceOrAudioChanged = settings.speechRate != currentSettings.speechRate ||
            settings.pitch != currentSettings.pitch ||
            settings.volume != currentSettings.volume ||
            settings.koreanVoiceName != currentSettings.koreanVoiceName ||
            settings.englishVoiceName != currentSettings.englishVoiceName ||
            settings.autoSwitchLanguage != currentSettings.autoSwitchLanguage ||
            settings.distinctFootnoteTone != currentSettings.distinctFootnoteTone

        currentSettings = settings
        stopAtReferences = stopAtRefs

        if (engineChanged) {
            val wasPlaying = playingFlag
            val savedIdx = _state.value.currentSegmentIndex
            pause()
            initTtsEngine(settings.enginePackage) {
                if (wasPlaying && segments.isNotEmpty()) {
                    playFrom(savedIdx)
                }
            }
        } else if (voiceOrAudioChanged && playingFlag) {
            // 재생 중 속도·음량·성우 변경 시 현재 문장부터 즉시 반영
            playFrom(_state.value.currentSegmentIndex)
        }
    }

    fun setQueue(
        newSegments: List<SpeechSegment>,
        newFootnotes: Map<String, FootnoteItem>,
        startIndex: Int = 0
    ) {
        if (segments == newSegments && footnotes == newFootnotes) {
            return
        }
        val wasPlaying = playingFlag
        stopInternal(resetFootnote = true)
        segments = newSegments
        footnotes = newFootnotes
        val clamped = if (newSegments.isEmpty()) 0 else startIndex.coerceIn(0, newSegments.lastIndex)
        _state.update {
            it.copy(
                isPlaying = false,
                isPaused = false,
                currentSegmentIndex = clamped,
                totalSegments = newSegments.size,
                currentWordRange = null,
                activeFootnote = null,
                statusMessage = null
            )
        }
        if (wasPlaying && newSegments.isNotEmpty()) {
            playFrom(clamped)
        }
    }

    fun togglePlayPause() {
        if (playingFlag) {
            pause()
        } else {
            if (segments.isEmpty()) return
            playFrom(_state.value.currentSegmentIndex)
        }
    }

    fun playFrom(index: Int) {
        if (segments.isEmpty()) return
        if (!_state.value.isReady || (!isFileBasedEngineSelected() && tts == null)) {
            _state.update { it.copy(statusMessage = "음성 엔진을 준비 중입니다. 잠시 후 다시 눌러주세요.") }
            return
        }

        if (!audioFocusController.requestFocusAndStartMonitoring()) {
            return
        }

        transientResumeJob?.cancel()
        transientResumeJob = null
        pausedForTransient = false
        val targetIndex = index.coerceIn(0, segments.lastIndex)
        consecutiveErrorCount = 0
        playingFlag = true
        _state.update {
            it.copy(
                isPlaying = true,
                isPaused = false,
                currentSegmentIndex = targetIndex,
                currentWordRange = null,
                statusMessage = null
            )
        }
        speakSegment(targetIndex)
    }

    fun pause(statusMessage: String? = null) {
        transientResumeJob?.cancel()
        transientResumeJob = null
        pausedForTransient = false
        playingFlag = false
        utteranceNonce++
        audioFocusController.abandonFocusAndStopMonitoring()
        stopEdgePlayback()
        runCatching { tts?.stop() }
        _state.update {
            it.copy(
                isPlaying = false,
                isPaused = true,
                currentWordRange = null,
                statusMessage = statusMessage ?: it.statusMessage
            )
        }
    }

    private fun pauseForTransient(reason: String) {
        transientResumeJob?.cancel()
        transientResumeJob = null
        if (!playingFlag && !pausedForTransient) return
        pausedForTransient = true
        playingFlag = false
        if (isFileBasedEngineSelected()) {
            runCatching {
                val mp = reusableMediaPlayer
                if (mp != null && mp.isPlaying) {
                    mp.pause()
                }
            }
        } else {
            runCatching { tts?.stop() }
        }
        _state.update {
            it.copy(
                isPlaying = false,
                isPaused = true,
                statusMessage = reason
            )
        }
    }

    private fun resumeFromTransient(delayMs: Long) {
        if (!pausedForTransient) return
        transientResumeJob?.cancel()
        transientResumeJob = edgeScope.launch {
            delay(delayMs)
            if (!pausedForTransient) return@launch
            pausedForTransient = false
            if (isFileBasedEngineSelected()) {
                val mp = reusableMediaPlayer
                if (mp != null && currentPlayingFilePath != null) {
                    val resumed = runCatching {
                        audioFocusController.notifySelfPlaybackTransition()
                        mp.start()
                    }.isSuccess
                    if (resumed) {
                        playingFlag = true
                        _state.update {
                            it.copy(
                                isPlaying = true,
                                isPaused = false,
                                statusMessage = null
                            )
                        }
                        return@launch
                    }
                }
            }
            if (segments.isNotEmpty()) {
                playFrom(_state.value.currentSegmentIndex)
            }
        }
    }

    fun nextSentence() {
        if (segments.isEmpty()) return
        val next = (_state.value.currentSegmentIndex + 1).coerceAtMost(segments.lastIndex)
        if (playingFlag) {
            playFrom(next)
        } else {
            _state.update { it.copy(currentSegmentIndex = next, activeFootnote = null, currentWordRange = null) }
            onProgressChanged(next, segments.size)
        }
    }

    fun prevSentence() {
        if (segments.isEmpty()) return
        val prev = (_state.value.currentSegmentIndex - 1).coerceAtLeast(0)
        if (playingFlag) {
            playFrom(prev)
        } else {
            _state.update { it.copy(currentSegmentIndex = prev, activeFootnote = null, currentWordRange = null) }
            onProgressChanged(prev, segments.size)
        }
    }

    fun jumpToParagraph(paragraphIndex: Int) {
        val target = segments.indexOfFirst { it.paragraphIndex >= paragraphIndex && !it.isFootnote }
        if (target >= 0) {
            playFrom(target)
        }
    }

    fun jumpToSentence(paragraphIndex: Int, sentenceIndex: Int) {
        val exact = segments.indexOfFirst {
            !it.isFootnote && it.paragraphIndex == paragraphIndex && it.sentenceIndexInParagraph == sentenceIndex
        }
        if (exact >= 0) {
            playFrom(exact)
        } else {
            jumpToParagraph(paragraphIndex)
        }
    }

    /**
     * '터치 시 읽기' 모드에서 사용자가 [각주 N] 칩을 탭했을 때 해당 각주만 즉시 낭독.
     */
    fun speakFootnoteOnce(footnote: FootnoteItem, spokenText: String, language: SpeechLanguage) {
        if (!_state.value.isReady) return

        playingFlag = false
        val nonce = ++utteranceNonce
        stopEdgePlayback()
        runCatching { tts?.stop() }

        if (isFileBasedEngineSelected()) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    isPaused = true,
                    activeFootnote = footnote,
                    statusMessage = null
                )
            }
            val voiceName = resolveFileEngineVoiceName(language)
            val (rate, pitch) = resolveAudioParams(isFootnote = true)
            edgePlayJob = edgeScope.launch {
                val res = synthesizeWithActiveFileEngine(spokenText, voiceName, language, rate, pitch)
                if (nonce != utteranceNonce) return@launch
                res.onSuccess { file ->
                    playMp3File(file, onCompleted = {
                        _state.update { it.copy(activeFootnote = null) }
                    }, onError = { msg ->
                        _state.update { it.copy(activeFootnote = null, statusMessage = msg) }
                    })
                }.onFailure { err ->
                    _state.update {
                        it.copy(
                            activeFootnote = null,
                            statusMessage = "음성 합성 실패: ${err.message ?: "설정을 확인해 주세요."}"
                        )
                    }
                }
            }
            return
        }

        val engine = tts ?: return
        applyVoiceAndAudio(engine, language, isFootnote = true)
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentSettings.volume.coerceIn(0f, 1f))
        }
        _state.update {
            it.copy(
                isPlaying = false,
                isPaused = true,
                activeFootnote = footnote,
                statusMessage = null
            )
        }
        engine.speak(spokenText, TextToSpeech.QUEUE_FLUSH, params, "tap_fn_${nonce}_${footnote.number}")
    }

    fun dismissActiveFootnote() {
        _state.update { it.copy(activeFootnote = null) }
    }

    fun previewVoice(option: VoiceOption) {
        if (!_state.value.isReady) return
        val wasPlaying = playingFlag
        if (wasPlaying) pause()

        val nonce = ++utteranceNonce
        val sampleText = if (option.language == SpeechLanguage.KOREAN) {
            "안녕하세요. 글숨 논문 낭독 성우 미리듣기입니다."
        } else {
            "Hello. This is a Geulsum English voice preview for reading academic papers."
        }

        if (isFileBasedEngineSelected()) {
            stopEdgePlayback()
            val rate = currentSettings.speechRate.coerceIn(0.5f, 3.0f)
            val pitch = currentSettings.pitch.coerceIn(0.6f, 1.5f)
            edgePlayJob = edgeScope.launch {
                val res = synthesizeWithActiveFileEngine(sampleText, option.name, option.language, rate, pitch)
                if (nonce != utteranceNonce) return@launch
                res.onSuccess { file ->
                    playMp3File(file, onCompleted = {}, onError = { msg ->
                        _state.update { it.copy(statusMessage = msg) }
                    })
                }.onFailure { err ->
                    _state.update { it.copy(statusMessage = "성우 미리듣기 실패: ${err.message ?: "설정을 확인해 주세요."}") }
                }
            }
            return
        }

        val engine = tts ?: return
        val voice = voiceMap[option.name]
        if (voice != null) {
            engine.voice = voice
        } else {
            engine.language = Locale.forLanguageTag(option.localeTag)
        }
        engine.setSpeechRate(currentSettings.speechRate.coerceIn(0.5f, 3.0f))
        engine.setPitch(currentSettings.pitch.coerceIn(0.6f, 1.5f))

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentSettings.volume.coerceIn(0f, 1f))
        }
        engine.speak(sampleText, TextToSpeech.QUEUE_FLUSH, params, "preview_$nonce")
    }

    fun clearStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }

    fun setSleepTimer(mode: SleepTimerMode) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        val mins = mode.durationMinutes
        if (mins != null) {
            var remaining = mins * 60
            _state.update {
                it.copy(
                    sleepTimerMode = mode,
                    sleepTimerRemainingSec = remaining,
                    statusMessage = "취침 타이머 설정: ${mode.labelKo}"
                )
            }
            sleepTimerJob = edgeScope.launch {
                while (remaining > 0) {
                    delay(1000L)
                    remaining--
                    _state.update { it.copy(sleepTimerRemainingSec = remaining) }
                }
                if (playingFlag) {
                    pause()
                }
                _state.update {
                    it.copy(
                        sleepTimerMode = SleepTimerMode.OFF,
                        sleepTimerRemainingSec = null,
                        statusMessage = "취침 타이머가 종료되어 낭독을 정지했습니다."
                    )
                }
            }
        } else {
            _state.update {
                it.copy(
                    sleepTimerMode = mode,
                    sleepTimerRemainingSec = null,
                    statusMessage = if (mode == SleepTimerMode.OFF) "취침 타이머가 해제되었습니다." else "취침 타이머 설정: ${mode.labelKo}"
                )
            }
        }
    }

    private fun checkSleepTimerStopBeforeNext(currentSeg: SpeechSegment, nextSeg: SpeechSegment, nextIdx: Int): Boolean {
        val mode = _state.value.sleepTimerMode
        val shouldStop = when (mode) {
            SleepTimerMode.END_OF_PARAGRAPH -> !nextSeg.isFootnote && nextSeg.paragraphIndex != currentSeg.paragraphIndex
            SleepTimerMode.END_OF_CHAPTER -> nextSeg.isHeading && nextSeg.paragraphIndex != currentSeg.paragraphIndex
            else -> false
        }
        if (shouldStop) {
            playingFlag = false
            _state.update {
                it.copy(
                    isPlaying = false,
                    isPaused = true,
                    currentSegmentIndex = nextIdx,
                    currentWordRange = null,
                    activeFootnote = null,
                    sleepTimerMode = SleepTimerMode.OFF,
                    sleepTimerRemainingSec = null,
                    statusMessage = "${mode.labelKo} 조건으로 자동 정지했습니다."
                )
            }
            onProgressChanged(nextIdx, segments.size)
            return true
        }
        return false
    }

    fun getEdgeClient(): EdgeNeuralTtsClient = edgeClient

    fun resolveEdgeVoiceAndParams(seg: SpeechSegment): Triple<String, Float, Float> {
        val lang = if (currentSettings.autoSwitchLanguage) seg.language else SpeechLanguage.KOREAN
        val voice = resolveEdgeVoiceName(lang)
        val (rate, pitch) = resolveAudioParams(isFootnote = seg.isFootnote)
        return Triple(voice, rate, pitch)
    }

    fun startSupertonicDownload() {
        supertonicDownloadJob?.cancel()
        supertonicDownloadJob = edgeScope.launch {
            supertonicModelManager.downloadAllModels()
        }
    }

    fun cancelSupertonicDownload() {
        supertonicDownloadJob?.cancel()
        supertonicDownloadJob = null
        supertonicModelManager.refreshState()
    }

    fun deleteSupertonicModels() {
        supertonicDownloadJob?.cancel()
        supertonicDownloadJob = null
        supertonicClient.release()
        edgeScope.launch {
            supertonicModelManager.deleteAllModels()
        }
    }

    fun exportSupertonicModels() {
        edgeScope.launch {
            supertonicModelManager.exportModelsToDownloads(context)
        }
    }

    fun startSupertonic2Download() {
        supertonic2DownloadJob?.cancel()
        supertonic2DownloadJob = edgeScope.launch {
            supertonic2ModelManager.downloadAllModels()
        }
    }

    fun cancelSupertonic2Download() {
        supertonic2DownloadJob?.cancel()
        supertonic2DownloadJob = null
        supertonic2ModelManager.refreshState()
    }

    fun deleteSupertonic2Models() {
        supertonic2DownloadJob?.cancel()
        supertonic2DownloadJob = null
        supertonic2Client.release()
        edgeScope.launch {
            supertonic2ModelManager.deleteAllModels()
        }
    }

    fun exportSupertonic2Models() {
        edgeScope.launch {
            supertonic2ModelManager.exportModelsToDownloads(context)
        }
    }

    fun shutdown() {
        sleepTimerJob?.cancel()
        supertonicDownloadJob?.cancel()
        supertonic2DownloadJob?.cancel()
        playingFlag = false
        utteranceNonce++
        audioFocusController.abandonFocusAndStopMonitoring()
        stopEdgePlayback()
        releaseMediaPlayer()
        supertonicClient.release()
        edgeScope.cancel()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }

    private fun initTtsEngine(enginePackage: String?, onReady: (() -> Unit)? = null) {
        stopEdgePlayback()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null

        if (systemEnginesCache.isEmpty()) {
            refreshSystemEnginesFromPackageManager()
        }

        if (isFileBasedEnginePackage(enginePackage)) {
            val allEngines = buildCombinedEngineList(systemEnginesCache)
            val (koVoices, enVoices) = voicesForFileEngine(enginePackage!!)
            _state.update {
                it.copy(
                    isReady = true,
                    activeEnginePackage = enginePackage,
                    availableEngines = allEngines,
                    koreanVoices = koVoices,
                    englishVoices = enVoices,
                    statusMessage = null
                )
            }
            onReady?.invoke()
            return
        }

        _state.update { it.copy(isReady = false) }

        val targetPackage = enginePackage?.takeIf { it.isNotBlank() && it != SYSTEM_DEFAULT_ENGINE_PACKAGE }

        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                val instance = tts ?: return@OnInitListener
                runCatching { instance.setAudioAttributes(audioFocusController.speechAudioAttributes) }
                configureListener(instance)
                scanEnginesAndVoices(instance, enginePackage)
                onReady?.invoke()
            } else {
                _state.update {
                    it.copy(
                        isReady = false,
                        statusMessage = "TTS 엔진 초기화에 실패했습니다. 기기 설정에서 음성 엔진을 확인해 주세요."
                    )
                }
            }
        }

        tts = if (targetPackage == null) {
            TextToSpeech(context.applicationContext, listener)
        } else {
            TextToSpeech(context.applicationContext, listener, targetPackage)
        }
    }

    private fun configureListener(instance: TextToSpeech) {
        instance.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (utteranceId == null || !utteranceId.startsWith("seg_")) return
                val parts = utteranceId.split("_")
                val nonce = parts.getOrNull(1)?.toLongOrNull() ?: return
                val idx = parts.getOrNull(2)?.toIntOrNull() ?: return
                if (nonce != utteranceNonce) return

                val seg = segments.getOrNull(idx)
                val fn = if (seg?.isFootnote == true) seg.footnoteNumber?.let { footnotes[it] } else null
                _state.update {
                    it.copy(
                        isPlaying = true,
                        isPaused = false,
                        currentSegmentIndex = idx,
                        currentWordRange = null,
                        activeFootnote = fn
                    )
                }
                onProgressChanged(idx, segments.size)
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                if (utteranceId == null || !utteranceId.startsWith("seg_")) return
                val parts = utteranceId.split("_")
                val nonce = parts.getOrNull(1)?.toLongOrNull() ?: return
                if (nonce != utteranceNonce) return
                if (start >= 0 && end > start) {
                    _state.update { it.copy(currentWordRange = start until end) }
                }
            }

            override fun onDone(utteranceId: String?) {
                if (utteranceId == null) return
                if (utteranceId.startsWith("tap_fn_")) {
                    _state.update { it.copy(activeFootnote = null) }
                    return
                }
                if (!utteranceId.startsWith("seg_")) return

                val parts = utteranceId.split("_")
                val nonce = parts.getOrNull(1)?.toLongOrNull() ?: return
                val idx = parts.getOrNull(2)?.toIntOrNull() ?: return
                if (nonce != utteranceNonce || !playingFlag) return

                val nextIdx = idx + 1
                if (nextIdx >= segments.size) {
                    playingFlag = false
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            isPaused = false,
                            currentWordRange = null,
                            activeFootnote = null,
                            statusMessage = "문서 끝까지 모두 읽었습니다."
                        )
                    }
                    return
                }

                val currentSeg = segments[idx]
                val nextSeg = segments[nextIdx]
                if (checkSleepTimerStopBeforeNext(currentSeg, nextSeg, nextIdx)) {
                    return
                }
                if (stopAtReferences && !currentSeg.isReferenceSection && nextSeg.isReferenceSection) {
                    playingFlag = false
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            isPaused = true,
                            currentSegmentIndex = nextIdx,
                            currentWordRange = null,
                            activeFootnote = null,
                            statusMessage = "참고문헌 구간에서 자동 정지했습니다."
                        )
                    }
                    onProgressChanged(nextIdx, segments.size)
                    return
                }

                speakSegment(nextIdx)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                handleError(utteranceId)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                handleError(utteranceId)
            }

            private fun handleError(utteranceId: String?) {
                if (utteranceId != null && utteranceId.startsWith("seg_")) {
                    val nonce = utteranceId.split("_").getOrNull(1)?.toLongOrNull()
                    if (nonce != utteranceNonce) return
                }
                playingFlag = false
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isPaused = true,
                        statusMessage = "음성 출력 중 오류가 발생했습니다. 다른 성우 또는 엔진을 선택해 보세요."
                    )
                }
            }
        })
    }

    private fun speakSegment(index: Int) {
        val seg = segments.getOrNull(index) ?: return
        val nonce = ++utteranceNonce

        val targetLang = if (currentSettings.autoSwitchLanguage) {
            seg.language
        } else {
            SpeechLanguage.KOREAN
        }

        if (isFileBasedEngineSelected()) {
            speakEdgeSegment(index, seg, targetLang, nonce)
            return
        }

        val engine = tts ?: return
        applyVoiceAndAudio(engine, targetLang, isFootnote = seg.isFootnote)

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentSettings.volume.coerceIn(0f, 1f))
        }

        val textToSpeak = seg.spokenText.take(3800)
        engine.speak(textToSpeak, TextToSpeech.QUEUE_FLUSH, params, "seg_${nonce}_$index")
    }

    private fun speakEdgeSegment(
        index: Int,
        seg: SpeechSegment,
        targetLang: SpeechLanguage,
        nonce: Long
    ) {
        stopEdgePlayback()
        val fn = if (seg.isFootnote) seg.footnoteNumber?.let { footnotes[it] } else null
        _state.update {
            it.copy(
                isPlaying = true,
                isPaused = false,
                currentSegmentIndex = index,
                currentWordRange = null,
                activeFootnote = fn
            )
        }
        onProgressChanged(index, segments.size)

        val voiceName = resolveFileEngineVoiceName(targetLang)
        val (rate, pitch) = resolveAudioParams(isFootnote = seg.isFootnote)
        val textToSpeak = seg.spokenText.take(2800)
        val reqKey = "${currentSettings.enginePackage}|$voiceName|${targetLang.name}|${"%.2f".format(rate)}|$textToSpeak"

        edgePlayJob = edgeScope.launch {
            val res = obtainSynthesizedFileWithRetry(
                reqKey = reqKey,
                text = textToSpeak,
                voiceName = voiceName,
                language = targetLang,
                rate = rate,
                pitch = pitch,
                isFootnote = seg.isFootnote
            )
            if (nonce != utteranceNonce || !playingFlag) return@launch
            res.onSuccess { file ->
                consecutiveErrorCount = 0
                currentPlayingFilePath = file.absolutePath
                supertonicClient.setProtectedCachePaths(setOf(file.absolutePath))

                // 현재 문장 재생이 시작된 직후에 다음 문장 1개를 미리 합성 (In-flight 재사용)
                segments.getOrNull(index + 1)?.let { nextSeg ->
                    val nextLang = if (currentSettings.autoSwitchLanguage) nextSeg.language else SpeechLanguage.KOREAN
                    val nextVoice = resolveFileEngineVoiceName(nextLang)
                    val (nextRate, nextPitch) = resolveAudioParams(isFootnote = nextSeg.isFootnote)
                    val nextText = nextSeg.spokenText.take(2800)
                    val nextKey = "${currentSettings.enginePackage}|$nextVoice|${nextLang.name}|${"%.2f".format(nextRate)}|$nextText"
                    if (prefetchKey != nextKey || prefetchDeferred?.isActive != true) {
                        prefetchKey = nextKey
                        prefetchDeferred = edgeScope.async {
                            synthesizeWithActiveFileEngine(
                                text = nextText,
                                voiceName = nextVoice,
                                language = nextLang,
                                rate = nextRate,
                                pitch = nextPitch,
                                isFootnote = nextSeg.isFootnote
                            )
                        }
                    }
                }
                val isSupertonic = currentSettings.enginePackage == SupertonicOnnxTtsClient.ENGINE_PACKAGE ||
                    currentSettings.enginePackage == SupertonicOnnxTtsClient.ENGINE_PACKAGE_V2
                val mpSpeed = if (isSupertonic) currentSettings.speechRate.coerceIn(0.5f, 3.0f) else 1.0f
                playMp3File(
                    file = file,
                    playbackSpeed = mpSpeed,
                    onCompleted = {
                        if (nonce != utteranceNonce || !playingFlag) return@playMp3File
                        edgeScope.launch {
                            if (nonce != utteranceNonce || !playingFlag) return@launch
                            advanceToNextSegment(index, seg)
                        }
                    },
                    onError = { msg ->
                        if (nonce != utteranceNonce || !playingFlag) return@playMp3File
                        handleSegmentFailure(index, seg, msg)
                    }
                )
            }.onFailure { err ->
                if (nonce != utteranceNonce || !playingFlag) return@launch
                val msg = if (currentSettings.enginePackage == EdgeNeuralTtsClient.ENGINE_PACKAGE) {
                    "Edge Neural 연결 실패 (오프라인이거나 일시적 오류). 삼성/Google TTS로 전환 가능합니다."
                } else {
                    err.message ?: "음성 합성에 실패했습니다. 설정창에서 엔진 설정을 확인해 주세요."
                }
                handleSegmentFailure(index, seg, msg)
            }
        }
    }

    private suspend fun obtainSynthesizedFileWithRetry(
        reqKey: String,
        text: String,
        voiceName: String,
        language: SpeechLanguage,
        rate: Float,
        pitch: Float,
        isFootnote: Boolean
    ): Result<File> {
        val deferred = if (prefetchKey == reqKey) prefetchDeferred else null
        if (deferred != null) {
            prefetchKey = null
            prefetchDeferred = null
            val preRes = deferred.await()
            if (preRes.isSuccess) return preRes
        }
        val first = synthesizeWithActiveFileEngine(text, voiceName, language, rate, pitch, isFootnote)
        if (first.isSuccess) return first
        delay(350L)
        return synthesizeWithActiveFileEngine(text, voiceName, language, rate, pitch, isFootnote)
    }

    private fun advanceToNextSegment(index: Int, seg: SpeechSegment) {
        val nextIdx = index + 1
        if (nextIdx >= segments.size) {
            playingFlag = false
            audioFocusController.abandonFocusAndStopMonitoring()
            _state.update {
                it.copy(
                    isPlaying = false,
                    isPaused = false,
                    currentWordRange = null,
                    activeFootnote = null,
                    statusMessage = "문서 끝까지 모두 읽었습니다."
                )
            }
            return
        }
        val nextSeg = segments[nextIdx]
        if (checkSleepTimerStopBeforeNext(seg, nextSeg, nextIdx)) {
            audioFocusController.abandonFocusAndStopMonitoring()
            return
        }
        if (stopAtReferences && !seg.isReferenceSection && nextSeg.isReferenceSection) {
            playingFlag = false
            audioFocusController.abandonFocusAndStopMonitoring()
            _state.update {
                it.copy(
                    isPlaying = false,
                    isPaused = true,
                    currentSegmentIndex = nextIdx,
                    currentWordRange = null,
                    activeFootnote = null,
                    statusMessage = "참고문헌 구간에서 자동 정지했습니다."
                )
            }
            onProgressChanged(nextIdx, segments.size)
            return
        }
        speakSegment(nextIdx)
    }

    private fun handleSegmentFailure(index: Int, seg: SpeechSegment, msg: String) {
        consecutiveErrorCount++
        if (consecutiveErrorCount < 3 && index + 1 < segments.size) {
            _state.update { it.copy(statusMessage = "일시적 오류로 다음 문장으로 건너뜁니다. ($consecutiveErrorCount/3)") }
            edgeScope.launch {
                delay(250L)
                if (playingFlag) {
                    advanceToNextSegment(index, seg)
                }
            }
            return
        }
        playingFlag = false
        audioFocusController.abandonFocusAndStopMonitoring()
        _state.update {
            it.copy(
                isPlaying = false,
                isPaused = true,
                statusMessage = msg
            )
        }
    }

    private fun getOrCreateMediaPlayer(): MediaPlayer {
        val existing = reusableMediaPlayer
        if (existing != null) return existing
        return MediaPlayer().apply {
            setAudioAttributes(audioFocusController.speechAudioAttributes)
            runCatching { setWakeMode(context.applicationContext, PowerManager.PARTIAL_WAKE_LOCK) }
        }.also { reusableMediaPlayer = it }
    }

    private fun releaseMediaPlayer() {
        runCatching { reusableMediaPlayer?.release() }
        reusableMediaPlayer = null
        currentPlayingFilePath = null
    }

    private fun playMp3File(
        file: File,
        playbackSpeed: Float = 1.0f,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        val nonce = utteranceNonce
        audioFocusController.notifySelfPlaybackTransition()
        runCatching {
            val vol = currentSettings.volume.coerceIn(0f, 1f)
            val mp = getOrCreateMediaPlayer()
            mp.reset()
            mp.setAudioAttributes(audioFocusController.speechAudioAttributes)
            runCatching { mp.setWakeMode(context.applicationContext, PowerManager.PARTIAL_WAKE_LOCK) }
            mp.setDataSource(file.absolutePath)
            mp.setVolume(vol, vol)
            mp.setOnCompletionListener {
                if (nonce == utteranceNonce) {
                    onCompleted()
                }
            }
            mp.setOnErrorListener { _, what, _ ->
                if (what == MediaPlayer.MEDIA_ERROR_SERVER_DIED) {
                    releaseMediaPlayer()
                }
                if (nonce == utteranceNonce) {
                    onError("오디오 재생 중 오류가 발생했습니다.")
                }
                true
            }
            mp.setOnPreparedListener { prepared ->
                if (nonce != utteranceNonce) return@setOnPreparedListener
                audioFocusController.notifySelfPlaybackTransition()
                runCatching { prepared.start() }.onSuccess {
                    if (kotlin.math.abs(playbackSpeed - 1.0f) > 0.02f) {
                        runCatching {
                            val params = prepared.playbackParams
                            params.speed = playbackSpeed.coerceIn(0.5f, 3.0f)
                            prepared.playbackParams = params
                        }
                    }
                }.onFailure { err ->
                    onError(err.message ?: "오디오를 시작할 수 없습니다.")
                }
            }
            mp.prepareAsync()
        }.onFailure { err ->
            releaseMediaPlayer()
            onError(err.message ?: "오디오 파일을 재생할 수 없습니다.")
        }
    }

    private fun stopEdgePlayback() {
        edgePlayJob?.cancel()
        edgePlayJob = null
        runCatching {
            val mp = reusableMediaPlayer
            if (mp != null) {
                mp.setOnCompletionListener(null)
                mp.setOnPreparedListener(null)
                mp.setOnErrorListener(null)
                if (mp.isPlaying) {
                    mp.stop()
                }
                mp.reset()
            }
        }
        currentPlayingFilePath = null
        supertonicClient.setProtectedCachePaths(emptySet())
        supertonic2Client.setProtectedCachePaths(emptySet())
    }

    private fun isFileBasedEnginePackage(pkg: String?): Boolean {
        return pkg == EdgeNeuralTtsClient.ENGINE_PACKAGE ||
            pkg == SupertonicOnnxTtsClient.ENGINE_PACKAGE ||
            pkg == SupertonicOnnxTtsClient.ENGINE_PACKAGE_V2 ||
            CloudAndCustomTtsClient.isCloudOrCustomEngine(pkg)
    }

    private fun isFileBasedEngineSelected(): Boolean {
        return isFileBasedEnginePackage(currentSettings.enginePackage)
    }

    private fun voicesForFileEngine(pkg: String): Pair<List<VoiceOption>, List<VoiceOption>> {
        return when (pkg) {
            EdgeNeuralTtsClient.ENGINE_PACKAGE -> EdgeNeuralTtsClient.KOREAN_VOICES to EdgeNeuralTtsClient.ENGLISH_VOICES
            CloudAndCustomTtsClient.ENGINE_GOOGLE_CLOUD -> CloudAndCustomTtsClient.GOOGLE_KOREAN_VOICES to CloudAndCustomTtsClient.GOOGLE_ENGLISH_VOICES
            CloudAndCustomTtsClient.ENGINE_AZURE_SPEECH -> CloudAndCustomTtsClient.AZURE_KOREAN_VOICES to CloudAndCustomTtsClient.AZURE_ENGLISH_VOICES
            CloudAndCustomTtsClient.ENGINE_CUSTOM_OPENAI -> CloudAndCustomTtsClient.CUSTOM_KOREAN_VOICES to CloudAndCustomTtsClient.CUSTOM_ENGLISH_VOICES
            SupertonicOnnxTtsClient.ENGINE_PACKAGE -> SupertonicOnnxTtsClient.KOREAN_VOICES to SupertonicOnnxTtsClient.ENGLISH_VOICES
            SupertonicOnnxTtsClient.ENGINE_PACKAGE_V2 -> SupertonicOnnxTtsClient.KOREAN_VOICES to SupertonicOnnxTtsClient.ENGLISH_VOICES
            else -> EdgeNeuralTtsClient.KOREAN_VOICES to EdgeNeuralTtsClient.ENGLISH_VOICES
        }
    }

    private fun resolveFileEngineVoiceName(language: SpeechLanguage): String {
        val pkg = currentSettings.enginePackage ?: EdgeNeuralTtsClient.ENGINE_PACKAGE
        val (koVoices, enVoices) = voicesForFileEngine(pkg)
        return when (language) {
            SpeechLanguage.KOREAN -> currentSettings.koreanVoiceName
                ?.takeIf { name -> koVoices.any { it.name == name } }
                ?: koVoices.first().name
            SpeechLanguage.ENGLISH -> currentSettings.englishVoiceName
                ?.takeIf { name -> enVoices.any { it.name == name } }
                ?: enVoices.first().name
        }
    }

    private suspend fun synthesizeWithActiveFileEngine(
        text: String,
        voiceName: String,
        language: SpeechLanguage,
        rate: Float,
        pitch: Float,
        isFootnote: Boolean = false
    ): Result<File> {
        val pkg = currentSettings.enginePackage ?: EdgeNeuralTtsClient.ENGINE_PACKAGE
        return when (pkg) {
            EdgeNeuralTtsClient.ENGINE_PACKAGE -> edgeClient.synthesizeToFile(text, voiceName, rate, pitch)
            SupertonicOnnxTtsClient.ENGINE_PACKAGE -> {
                val synthSpeed = if (isFootnote && currentSettings.distinctFootnoteTone) 0.96f else 1.0f
                supertonicClient.synthesizeToFile(text, voiceName, language, synthSpeed)
            }
            SupertonicOnnxTtsClient.ENGINE_PACKAGE_V2 -> {
                val synthSpeed = if (isFootnote && currentSettings.distinctFootnoteTone) 0.96f else 1.0f
                supertonic2Client.synthesizeToFile(text, voiceName, language, synthSpeed)
            }
            else -> cloudAndCustomClient.synthesizeToFile(
                enginePackage = pkg,
                text = text,
                voiceName = voiceName,
                language = language,
                rate = rate,
                pitch = pitch,
                settings = currentSettings
            )
        }
    }

    private fun resolveEdgeVoiceName(language: SpeechLanguage): String {
        return resolveFileEngineVoiceName(language)
    }

    private fun resolveAudioParams(isFootnote: Boolean): Pair<Float, Float> {
        val baseRate = currentSettings.speechRate.coerceIn(0.5f, 3.0f)
        val basePitch = currentSettings.pitch.coerceIn(0.6f, 1.5f)
        val finalRate = if (isFootnote && currentSettings.distinctFootnoteTone) {
            (baseRate * 0.94f).coerceIn(0.5f, 3.0f)
        } else {
            baseRate
        }
        val finalPitch = if (isFootnote && currentSettings.distinctFootnoteTone) {
            (basePitch * 1.07f).coerceIn(0.6f, 1.5f)
        } else {
            basePitch
        }
        return finalRate to finalPitch
    }

    private fun applyVoiceAndAudio(
        engine: TextToSpeech,
        language: SpeechLanguage,
        isFootnote: Boolean
    ) {
        val preferredVoiceName = when (language) {
            SpeechLanguage.KOREAN -> currentSettings.koreanVoiceName
            SpeechLanguage.ENGLISH -> currentSettings.englishVoiceName
        }

        val selectedVoice = preferredVoiceName?.let { voiceMap[it] }
        if (selectedVoice != null) {
            engine.voice = selectedVoice
        } else {
            val fallbackLocale = if (language == SpeechLanguage.KOREAN) Locale.KOREAN else Locale.US
            engine.language = fallbackLocale
        }

        val baseRate = currentSettings.speechRate.coerceIn(0.5f, 3.0f)
        val basePitch = currentSettings.pitch.coerceIn(0.6f, 1.5f)

        val finalRate = if (isFootnote && currentSettings.distinctFootnoteTone) {
            (baseRate * 0.94f).coerceIn(0.5f, 3.0f)
        } else {
            baseRate
        }
        val finalPitch = if (isFootnote && currentSettings.distinctFootnoteTone) {
            (basePitch * 1.07f).coerceIn(0.6f, 1.5f)
        } else {
            basePitch
        }

        engine.setSpeechRate(finalRate)
        engine.setPitch(finalPitch)
    }

    private fun scanEnginesAndVoices(instance: TextToSpeech, requestedEngine: String?) {
        val engines = runCatching { instance.engines }
            .getOrDefault(emptyList())
            .map { info ->
                val friendlyLabel = when (info.name) {
                    "com.samsung.SMT" -> "삼성 TTS"
                    "com.google.android.tts" -> "Google 음성 합성"
                    else -> info.label.ifBlank { info.name }
                }
                TtsEngineInfo(packageName = info.name, label = friendlyLabel)
            }
            .sortedBy {
                when (it.packageName) {
                    "com.samsung.SMT" -> 0
                    "com.google.android.tts" -> 1
                    else -> 2
                }
            }

        val scannedList = engines.toMutableList()
        if (scannedList.none { it.packageName == "com.samsung.SMT" } &&
            android.os.Build.MANUFACTURER.equals("samsung", ignoreCase = true)
        ) {
            scannedList.add(0, TtsEngineInfo("com.samsung.SMT", "삼성 TTS"))
        }

        systemEnginesCache.clear()
        systemEnginesCache.addAll(scannedList)

        val allEngines = buildCombinedEngineList(scannedList)

        val rawVoices = runCatching { instance.voices }.getOrNull().orEmpty()
        val usableVoices = rawVoices.filter { voice ->
            val features = runCatching { voice.features }.getOrNull().orEmpty()
            !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        }

        voiceMap = usableVoices.associateBy { it.name }

        val koVoices = buildVoiceOptions(
            voices = usableVoices.filter { it.locale.language.equals("ko", ignoreCase = true) },
            language = SpeechLanguage.KOREAN
        )
        val enVoices = buildVoiceOptions(
            voices = usableVoices.filter { it.locale.language.equals("en", ignoreCase = true) },
            language = SpeechLanguage.ENGLISH
        )

        val activePkg = if (requestedEngine.isNullOrBlank() || requestedEngine == SYSTEM_DEFAULT_ENGINE_PACKAGE) {
            SYSTEM_DEFAULT_ENGINE_PACKAGE
        } else {
            requestedEngine
        }

        _state.update {
            it.copy(
                isReady = true,
                activeEnginePackage = activePkg,
                availableEngines = allEngines,
                koreanVoices = koVoices,
                englishVoices = enVoices
            )
        }
    }

    private fun refreshSystemEnginesFromPackageManager() {
        val pm = context.packageManager
        val discovered = linkedMapOf<String, TtsEngineInfo>()

        val intent = android.content.Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
        val services = runCatching { pm.queryIntentServices(intent, 0) }.getOrDefault(emptyList())
        for (ri in services) {
            val pkg = ri.serviceInfo?.packageName ?: continue
            val rawLabel = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
            val label = when (pkg) {
                "com.samsung.SMT" -> "삼성 TTS"
                "com.google.android.tts" -> "Google 음성 합성"
                else -> rawLabel
            }
            discovered[pkg] = TtsEngineInfo(pkg, label)
        }

        // 삼성 TTS 패키지 직접 확인 (삼성 기기에서는 항상 노출 보장)
        if (!discovered.containsKey("com.samsung.SMT")) {
            val hasSamsung = runCatching { pm.getPackageInfo("com.samsung.SMT", 0) }.isSuccess ||
                android.os.Build.MANUFACTURER.equals("samsung", ignoreCase = true)
            if (hasSamsung) {
                discovered["com.samsung.SMT"] = TtsEngineInfo("com.samsung.SMT", "삼성 TTS")
            }
        }

        systemEnginesCache.clear()
        systemEnginesCache.addAll(
            discovered.values.sortedBy {
                when (it.packageName) {
                    "com.samsung.SMT" -> 0
                    "com.google.android.tts" -> 1
                    else -> 2
                }
            }
        )
    }

    private fun buildCombinedEngineList(systemEngines: List<TtsEngineInfo>): List<TtsEngineInfo> {
        val defaultSystem = TtsEngineInfo(
            packageName = SYSTEM_DEFAULT_ENGINE_PACKAGE,
            label = "기기 기본 TTS"
        )
        val edgeEngine = TtsEngineInfo(
            packageName = EdgeNeuralTtsClient.ENGINE_PACKAGE,
            label = "Microsoft Edge"
        )
        val supertonicEngine = TtsEngineInfo(
            packageName = SupertonicOnnxTtsClient.ENGINE_PACKAGE,
            label = "Supertonic 3"
        )
        val supertonic2Engine = TtsEngineInfo(
            packageName = SupertonicOnnxTtsClient.ENGINE_PACKAGE_V2,
            label = "Supertonic 2"
        )
        val googleCloudEngine = TtsEngineInfo(
            packageName = CloudAndCustomTtsClient.ENGINE_GOOGLE_CLOUD,
            label = "Google Cloud TTS"
        )
        val azureSpeechEngine = TtsEngineInfo(
            packageName = CloudAndCustomTtsClient.ENGINE_AZURE_SPEECH,
            label = "Azure AI Speech"
        )
        val customOpenAiEngine = TtsEngineInfo(
            packageName = CloudAndCustomTtsClient.ENGINE_CUSTOM_OPENAI,
            label = "로컬 TTS 서버"
        )
        return listOf(defaultSystem) +
            systemEngines.distinctBy { it.packageName } +
            listOf(
                edgeEngine,
                supertonicEngine,
                supertonic2Engine,
                azureSpeechEngine,
                googleCloudEngine,
                customOpenAiEngine
            )
    }

    companion object {
        const val SYSTEM_DEFAULT_ENGINE_PACKAGE = "__system_default__"
    }

    private fun buildVoiceOptions(voices: List<Voice>, language: SpeechLanguage): List<VoiceOption> {
        val sorted = voices.sortedWith(
            compareBy<Voice> { it.isNetworkConnectionRequired }
                .thenByDescending { it.quality }
                .thenBy { it.name }
        )
        return sorted.mapIndexed { idx, voice ->
            val modeTag = if (voice.isNetworkConnectionRequired) "온라인" else "오프라인"
            val qualityTag = when {
                voice.quality >= Voice.QUALITY_HIGH -> "고음질"
                voice.quality >= Voice.QUALITY_NORMAL -> "표준"
                else -> "기본"
            }
            val region = voice.locale.country.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
            val prefix = if (language == SpeechLanguage.KOREAN) "한국어 성우" else "English$region"
            val shortCode = voice.name.substringAfterLast('-').take(8)
            VoiceOption(
                name = voice.name,
                displayName = "$prefix ${idx + 1} ($modeTag · $qualityTag · $shortCode)",
                localeTag = voice.locale.toLanguageTag(),
                language = language,
                isNetwork = voice.isNetworkConnectionRequired,
                quality = voice.quality
            )
        }
    }

    private fun stopInternal(resetFootnote: Boolean) {
        playingFlag = false
        utteranceNonce++
        audioFocusController.abandonFocusAndStopMonitoring()
        stopEdgePlayback()
        runCatching { tts?.stop() }
        if (resetFootnote) {
            _state.update { it.copy(activeFootnote = null) }
        }
    }
}
