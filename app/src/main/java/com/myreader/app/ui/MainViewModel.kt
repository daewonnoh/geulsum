package com.myreader.app.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.myreader.app.audio.VoiceMemoManager
import com.myreader.app.audio.VoiceMemoState
import com.myreader.app.data.AnnotationEntity
import com.myreader.app.data.AppDatabase
import com.myreader.app.data.DocumentEntity
import com.myreader.app.data.DocumentRepository
import com.myreader.app.data.MarkdownExporter
import com.myreader.app.data.NoteExportFormat
import com.myreader.app.data.PronunciationRuleEntity
import com.myreader.app.data.ReadingLogEntity
import com.myreader.app.data.ReadingStatsCalculator
import com.myreader.app.data.ReadingStatsSummary
import com.myreader.app.data.SettingsRepository
import com.myreader.app.model.AnnotationItem
import com.myreader.app.model.CropMargins
import com.myreader.app.model.FootnoteItem
import com.myreader.app.model.FootnoteMode
import com.myreader.app.model.HighlightColor
import com.myreader.app.model.ParsedDocument
import com.myreader.app.model.PronunciationRule
import com.myreader.app.model.ReaderThemeMode
import com.myreader.app.model.ReaderViewMode
import com.myreader.app.model.SleepTimerMode
import com.myreader.app.model.SmartFilterConfig
import com.myreader.app.model.SpeechSegment
import com.myreader.app.model.TtsSettings
import com.myreader.app.model.VoiceOption
import com.myreader.app.parser.SmartTextProcessor
import com.myreader.app.parser.SpeechQueueBuilder
import com.myreader.app.GeulsumApp
import com.myreader.app.tts.AudioExporter
import com.myreader.app.tts.GeulsumTtsManager
import com.myreader.app.tts.PlaybackState
import com.myreader.app.tts.ReaderMediaBridge
import com.myreader.app.tts.SupertonicModelState
import com.myreader.app.update.AppUpdateInfo
import com.myreader.app.update.AppUpdateManager
import com.myreader.app.update.UpdateCheckResult
import com.myreader.app.update.UpdateUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

data class ReaderUiState(
    val isLoadingDocument: Boolean = false,
    val loadingMessage: String? = null,
    val openDocument: ParsedDocument? = null,
    val openEntity: DocumentEntity? = null,
    val segments: List<SpeechSegment> = emptyList(),
    val errorMessage: String? = null,
    val showSettingsSheet: Boolean = false,
    val showAnnotationsSheet: Boolean = false,
    val showReadingStatsScreen: Boolean = false,
    val viewMode: ReaderViewMode = ReaderViewMode.REFLOW,
    val isCropEditMode: Boolean = false,
    val noteTargetSegment: SpeechSegment? = null,
    val audioJobStatus: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getInstance(application)
    private val documentRepository = DocumentRepository(application, db.documentDao(), db.documentCropDao())
    private val settingsRepository = SettingsRepository(application)
    private val pronunciationDao = db.pronunciationRuleDao()
    private val annotationDao = db.annotationDao()
    private val cropDao = db.documentCropDao()
    private val readingLogDao = db.readingLogDao()
    private val voiceMemoManager = VoiceMemoManager(application)
    private val appUpdateManager = AppUpdateManager(application)

    val readingStats: StateFlow<ReadingStatsSummary> = readingLogDao.observeAll()
        .map { logs -> ReadingStatsCalculator.calculate(logs) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ReadingStatsSummary())

    private var activePlayStartElapsedMs: Long? = null
    private var activePlayDocId: String? = null
    private var activePlayDocTitle: String? = null
    private var activePlayDocFormat: String? = null
    private var lastTrackedSegIndex: Int = -1
    private var pendingSentenceDelta: Int = 0

    val currentVersionName: String = appUpdateManager.currentVersionName

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    val voiceMemoState: StateFlow<VoiceMemoState> = voiceMemoManager.state

    val documents: StateFlow<List<DocumentEntity>> = documentRepository.documents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val ttsSettings: StateFlow<TtsSettings> = settingsRepository.ttsSettings
    val themeMode: StateFlow<ReaderThemeMode> = settingsRepository.themeMode
    val fontSizeSp: StateFlow<Float> = settingsRepository.fontSizeSp
    val dismissedReadingTip: StateFlow<Boolean> = settingsRepository.dismissedReadingTip
    val dismissedFormatTip: StateFlow<Boolean> = settingsRepository.dismissedFormatTip

    fun dismissReadingTip() = settingsRepository.dismissReadingTip()
    fun dismissFormatTip() = settingsRepository.dismissFormatTip()
    fun restoreAllLibraryTips() = settingsRepository.restoreAllLibraryTips()

    val pronunciationRules: StateFlow<List<PronunciationRule>> = pronunciationDao.observeAll()
        .combine(MutableStateFlow(Unit)) { entities, _ ->
            entities.map {
                PronunciationRule(
                    id = it.id,
                    pattern = it.pattern,
                    replacement = it.replacement,
                    isRegex = it.isRegex,
                    enabled = it.enabled
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filterConfig: StateFlow<SmartFilterConfig> = combine(
        settingsRepository.filterConfig,
        pronunciationRules
    ) { base, rules ->
        base.copy(pronunciationRules = rules)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepository.filterConfig.value)

    private val _readerState = MutableStateFlow(ReaderUiState())
    val readerState: StateFlow<ReaderUiState> = _readerState.asStateFlow()

    private val ttsManager: GeulsumTtsManager = (application as GeulsumApp).ttsManager

    val playbackState: StateFlow<PlaybackState> = ttsManager.state
    val supertonicModelState: StateFlow<SupertonicModelState> = ttsManager.supertonicModelState
    val supertonic2ModelState: StateFlow<SupertonicModelState> = ttsManager.supertonic2ModelState

    fun downloadSupertonicModels() = ttsManager.startSupertonicDownload()
    fun cancelSupertonicDownload() = ttsManager.cancelSupertonicDownload()
    fun deleteSupertonicModels() = ttsManager.deleteSupertonicModels()
    fun exportSupertonicModels() = ttsManager.exportSupertonicModels()

    fun downloadSupertonic2Models() = ttsManager.startSupertonic2Download()
    fun cancelSupertonic2Download() = ttsManager.cancelSupertonic2Download()
    fun deleteSupertonic2Models() = ttsManager.deleteSupertonic2Models()
    fun exportSupertonic2Models() = ttsManager.exportSupertonic2Models()

    val hasSeenOnboarding: StateFlow<Boolean> = settingsRepository.hasSeenOnboarding
    fun completeOnboarding() = settingsRepository.setHasSeenOnboarding(true)
    fun reopenOnboarding() = settingsRepository.setHasSeenOnboarding(false)

    val currentAnnotations: StateFlow<List<AnnotationItem>> = _readerState
        .map { it.openDocument?.id }
        .flatMapLatest { docId ->
            if (docId == null) flowOf(emptyList())
            else annotationDao.observeForDocument(docId).map { list ->
                list.map { e ->
                    AnnotationItem(
                        id = e.id,
                        documentId = e.documentId,
                        paragraphIndex = e.paragraphIndex,
                        sentenceIndex = e.sentenceIndex,
                        quoteText = e.quoteText,
                        color = runCatching { HighlightColor.valueOf(e.colorName) }.getOrDefault(HighlightColor.YELLOW),
                        noteText = e.noteText,
                        voiceMemoPath = e.voiceMemoPath,
                        voiceDurationMs = e.voiceDurationMs,
                        createdAtEpochMs = e.createdAtEpochMs
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentCropMargins: StateFlow<CropMargins> = _readerState
        .map { it.openDocument?.id }
        .flatMapLatest { docId ->
            if (docId == null) flowOf(CropMargins())
            else cropDao.observeForDocument(docId).map { e ->
                if (e == null) CropMargins() else CropMargins(e.left, e.top, e.right, e.bottom)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CropMargins())

    private var voiceMemoAnchorSegment: SpeechSegment? = null
    private var resumeTtsAfterVoiceMemo: Boolean = false
    private var audioExportJob: Job? = null
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null

    init {
        viewModelScope.launch {
            val crashFile = File(getApplication<Application>().filesDir, "last_crash.txt")
            if (crashFile.exists()) {
                val text = runCatching { crashFile.readText() }.getOrNull()
                runCatching { crashFile.delete() }
                if (!text.isNullOrBlank()) {
                    _readerState.update {
                        it.copy(errorMessage = "이전 종료 원인:\n${text.lines().take(6).joinToString("\n")}")
                    }
                }
            }
            documentRepository.ensureSampleDocument()
        }
        ttsManager.setProgressListener { segIdx, total ->
            val docId = _readerState.value.openDocument?.id ?: return@setProgressListener
            viewModelScope.launch {
                documentRepository.saveProgress(docId, segIdx, total)
            }
        }
        ttsManager.initializeIfNeeded(ttsSettings.value, filterConfig.value.stopAtReferences)

        ReaderMediaBridge.onPlay = { ttsManager.togglePlayPause() }
        ReaderMediaBridge.onPause = { ttsManager.pause() }
        ReaderMediaBridge.onNext = { ttsManager.nextSentence() }
        ReaderMediaBridge.onPrevious = { ttsManager.prevSentence() }

        viewModelScope.launch {
            var lastServicePlayingState = false
            playbackState.collect { pb ->
                val openDoc = _readerState.value.openDocument
                val docTitle = openDoc?.title ?: "글숨"
                val seg = _readerState.value.segments.getOrNull(pb.currentSegmentIndex)
                val subtitle = seg?.displayText?.take(45) ?: "논문 낭독 준비"
                ReaderMediaBridge.updateState(docTitle, subtitle, pb.isPlaying)
                if (pb.isPlaying && !lastServicePlayingState) {
                    ReaderMediaBridge.startServiceIfNeeded(getApplication())
                }
                lastServicePlayingState = pb.isPlaying

                // 실제 낭독 시간 및 문장 수 자동 집계
                if (pb.isPlaying && openDoc != null) {
                    if (activePlayDocId != null && activePlayDocId != openDoc.id) {
                        flushReadingLog()
                    }
                    if (activePlayStartElapsedMs == null) {
                        activePlayStartElapsedMs = SystemClock.elapsedRealtime()
                        activePlayDocId = openDoc.id
                        activePlayDocTitle = openDoc.title
                        activePlayDocFormat = openDoc.format.name
                        lastTrackedSegIndex = pb.currentSegmentIndex
                    } else if (pb.currentSegmentIndex != lastTrackedSegIndex) {
                        if (lastTrackedSegIndex >= 0 && pb.currentSegmentIndex > lastTrackedSegIndex) {
                            pendingSentenceDelta += 1
                        }
                        lastTrackedSegIndex = pb.currentSegmentIndex
                    }
                } else {
                    flushReadingLog()
                }
            }
        }

        // 재생 중 15초마다 독서 기록을 안전하게 DB에 반영
        viewModelScope.launch {
            while (true) {
                delay(15_000L)
                if (activePlayStartElapsedMs != null) {
                    flushReadingLog(keepTracking = true)
                }
            }
        }

        // 필터·발음 사전 변경 시 열린 문서의 재생 큐 자동 재구성
        viewModelScope.launch {
            combine(ttsSettings, filterConfig) { tts, filter -> tts to filter }
                .collect { (tts, filter) ->
                    ttsManager.updateSettings(tts, filter.stopAtReferences)
                    rebuildQueueIfOpen(tts, filter)
                }
        }

        // 앱 시작 시 백그라운드에서 새 버전 조용히 확인
        checkForUpdates(manual = false)
    }

    fun importDocument(uri: Uri) {
        viewModelScope.launch {
            _readerState.update { it.copy(isLoadingDocument = true, errorMessage = null) }
            val result = documentRepository.importDocument(uri)
            result.onSuccess { entity ->
                openDocument(entity)
            }.onFailure { err ->
                _readerState.update {
                    it.copy(
                        isLoadingDocument = false,
                        errorMessage = err.message ?: "문서를 불러오지 못했습니다."
                    )
                }
            }
        }
    }

    fun openDocument(entity: DocumentEntity) {
        viewModelScope.launch {
            _readerState.update {
                it.copy(
                    isLoadingDocument = true,
                    loadingMessage = "문서와 각주 구조를 분석하는 중...",
                    errorMessage = null
                )
            }
            val result = documentRepository.loadParsedDocument(
                entity = entity,
                onOcrProgress = { page, total ->
                    _readerState.update {
                        it.copy(loadingMessage = "폰트 인코딩 손상 감지 · 한글 OCR 복원 중 ($page/$total 페이지)")
                    }
                }
            )
            result.onSuccess { parsed ->
                val queue = SpeechQueueBuilder.buildQueue(
                    document = parsed,
                    footnoteMode = ttsSettings.value.footnoteMode,
                    filterConfig = filterConfig.value,
                    announceFootnoteCue = ttsSettings.value.announceFootnoteCue
                )
                val initialViewMode = if (parsed.format == com.myreader.app.model.DocumentFormat.SAMPLE) {
                    ReaderViewMode.REFLOW
                } else {
                    ReaderViewMode.ORIGINAL
                }
                _readerState.update {
                    it.copy(
                        isLoadingDocument = false,
                        loadingMessage = null,
                        openDocument = parsed,
                        openEntity = entity,
                        segments = queue,
                        errorMessage = null,
                        viewMode = initialViewMode,
                        isCropEditMode = false
                    )
                }
                val savedStart = entity.lastSegmentIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
                ttsManager.setQueue(queue, parsed.footnotes, startIndex = savedStart)
            }.onFailure { err ->
                _readerState.update {
                    it.copy(
                        isLoadingDocument = false,
                        loadingMessage = null,
                        errorMessage = err.message ?: "문서를 열 수 없습니다."
                    )
                }
            }
        }
    }

    fun closeDocument() {
        flushReadingLog()
        ttsManager.pause()
        voiceMemoManager.stopPlayback()
        _readerState.update {
            it.copy(
                openDocument = null,
                openEntity = null,
                segments = emptyList(),
                showSettingsSheet = false,
                showAnnotationsSheet = false,
                isCropEditMode = false,
                noteTargetSegment = null
            )
        }
    }

    fun openReadingStats() {
        flushReadingLog(keepTracking = activePlayStartElapsedMs != null)
        _readerState.update { it.copy(showReadingStatsScreen = true) }
    }

    fun closeReadingStats() {
        _readerState.update { it.copy(showReadingStatsScreen = false) }
    }

    private fun flushReadingLog(keepTracking: Boolean = false) {
        val startMs = activePlayStartElapsedMs
        val docId = activePlayDocId
        val docTitle = activePlayDocTitle
        val docFormat = activePlayDocFormat
        val sentences = pendingSentenceDelta

        val now = SystemClock.elapsedRealtime()
        val elapsedSec = if (startMs != null) ((now - startMs) / 1000L).coerceAtLeast(0L) else 0L

        if (keepTracking && startMs != null) {
            activePlayStartElapsedMs = now
        } else {
            activePlayStartElapsedMs = null
            activePlayDocId = null
            activePlayDocTitle = null
            activePlayDocFormat = null
            lastTrackedSegIndex = -1
        }
        pendingSentenceDelta = 0

        if (docId == null || docTitle == null || docFormat == null) return
        if (elapsedSec <= 0L && sentences <= 0) return

        val dateKey = ReadingStatsCalculator.formatDateKey(LocalDate.now())
        viewModelScope.launch {
            val existing = readingLogDao.getLog(dateKey, docId)
            val updated = if (existing == null) {
                ReadingLogEntity(
                    dateKey = dateKey,
                    documentId = docId,
                    documentTitle = docTitle,
                    documentFormat = docFormat,
                    durationSeconds = elapsedSec,
                    sentenceCount = sentences,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
            } else {
                existing.copy(
                    documentTitle = docTitle,
                    documentFormat = docFormat,
                    durationSeconds = existing.durationSeconds + elapsedSec,
                    sentenceCount = existing.sentenceCount + sentences,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
            }
            readingLogDao.upsert(updated)
        }
    }

    fun deleteDocument(entity: DocumentEntity) {
        viewModelScope.launch {
            if (_readerState.value.openDocument?.id == entity.id) {
                closeDocument()
            }
            documentRepository.deleteDocument(entity)
        }
    }

    fun togglePlayPause() = ttsManager.togglePlayPause()
    fun playFromSegment(index: Int) = ttsManager.playFrom(index)
    fun nextSentence() = ttsManager.nextSentence()
    fun prevSentence() = ttsManager.prevSentence()
    fun jumpToParagraph(paragraphIndex: Int) = ttsManager.jumpToParagraph(paragraphIndex)
    fun jumpToSentence(paragraphIndex: Int, sentenceIndex: Int) = ttsManager.jumpToSentence(paragraphIndex, sentenceIndex)
    fun setSleepTimer(mode: SleepTimerMode) = ttsManager.setSleepTimer(mode)

    fun seekToProgress(fraction: Float) {
        val segs = _readerState.value.segments
        if (segs.isEmpty()) return
        val target = ((segs.size - 1) * fraction.coerceIn(0f, 1f)).toInt().coerceIn(0, segs.lastIndex)
        ttsManager.playFrom(target)
    }

    fun shareSegmentToExternal(segment: SpeechSegment, askAi: Boolean) {
        val textToSend = if (askAi) {
            "다음 학술 문장의 핵심 의미와 전문 용어를 이해하기 쉽게 설명해 주세요:\n\n\"${segment.displayText}\""
        } else {
            segment.displayText
        }
        val title = if (askAi) "AI 앱(ChatGPT · Gemini 등)으로 질문" else "사전 · 외부 앱으로 보내기"
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, textToSend)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(sendIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        getApplication<Application>().startActivity(chooser)
    }

    fun cacheCurrentDocumentAudio() {
        val segs = _readerState.value.segments
        if (segs.isEmpty()) return
        audioExportJob?.cancel()
        audioExportJob = viewModelScope.launch {
            _readerState.update { it.copy(audioJobStatus = "오프라인 음성 캐싱 준비 중... (0/${segs.size})") }
            val result = AudioExporter.cacheDocumentAudio(
                segments = segs,
                edgeClient = ttsManager.getEdgeClient(),
                resolveVoice = { seg -> ttsManager.resolveEdgeVoiceAndParams(seg) },
                onProgress = { done, total ->
                    _readerState.update { it.copy(audioJobStatus = "오프라인 음성 캐싱 중... ($done/$total 문장)") }
                }
            )
            result.onSuccess { count ->
                _readerState.update { it.copy(audioJobStatus = "오프라인 음성 캐싱 완료! (${count}문장 저장됨 · 비행기/지하철 재생 가능)") }
            }.onFailure { err ->
                _readerState.update { it.copy(audioJobStatus = "오프라인 캐싱 중단: ${err.message ?: "네트워크를 확인해 주세요."}") }
            }
        }
    }

    fun exportCurrentDocumentToMp3() {
        val doc = _readerState.value.openDocument ?: return
        val segs = _readerState.value.segments
        if (segs.isEmpty()) return
        audioExportJob?.cancel()
        audioExportJob = viewModelScope.launch {
            _readerState.update { it.copy(audioJobStatus = "MP3 파일 생성 중... (0/${segs.size})") }
            val app = getApplication<Application>()
            val result = AudioExporter.exportDocumentToMp3(
                context = app,
                documentTitle = doc.title,
                segments = segs,
                edgeClient = ttsManager.getEdgeClient(),
                resolveVoice = { seg -> ttsManager.resolveEdgeVoiceAndParams(seg) },
                onProgress = { done, total ->
                    _readerState.update { it.copy(audioJobStatus = "MP3 파일 생성 중... ($done/$total 문장)") }
                }
            )
            result.onSuccess { mp3File ->
                _readerState.update { it.copy(audioJobStatus = "MP3 생성 완료: ${mp3File.name}") }
                runCatching {
                    val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", mp3File)
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "audio/mpeg"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, doc.title)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val chooser = Intent.createChooser(shareIntent, "MP3 오디오 파일 공유 · 저장").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    app.startActivity(chooser)
                }
            }.onFailure { err ->
                _readerState.update { it.copy(audioJobStatus = "MP3 내보내기 실패: ${err.message ?: "네트워크를 확인해 주세요."}") }
            }
        }
    }

    fun clearAudioJobStatus() {
        _readerState.update { it.copy(audioJobStatus = null) }
    }

    fun switchToOfflineSystemTts() {
        updateTtsSettings {
            it.copy(
                enginePackage = null,
                koreanVoiceName = null,
                englishVoiceName = null
            )
        }
        ttsManager.clearStatusMessage()
    }

    fun onFootnoteChipClicked(footnoteNumber: String) {
        val doc = _readerState.value.openDocument ?: return
        val fn: FootnoteItem = doc.footnotes[footnoteNumber] ?: return
        val lang = SmartTextProcessor.detectLanguage(fn.text)
        val processed = SmartTextProcessor.processForSpeech(fn.text, filterConfig.value, lang)
        val spoken = if (ttsSettings.value.announceFootnoteCue) {
            if (lang.localeTag.startsWith("ko")) "각주 ${fn.number}번. $processed"
            else "Footnote ${fn.number}. $processed"
        } else {
            processed
        }
        ttsManager.speakFootnoteOnce(fn, spoken, lang)
    }

    fun dismissFootnoteCard() = ttsManager.dismissActiveFootnote()
    fun previewVoice(option: VoiceOption) = ttsManager.previewVoice(option)
    fun clearMessages() {
        _readerState.update { it.copy(errorMessage = null) }
        ttsManager.clearStatusMessage()
    }

    fun setShowSettingsSheet(show: Boolean) {
        _readerState.update { it.copy(showSettingsSheet = show) }
    }

    fun setShowAnnotationsSheet(show: Boolean) {
        _readerState.update { it.copy(showAnnotationsSheet = show) }
    }

    fun toggleViewMode() {
        _readerState.update {
            val next = if (it.viewMode == ReaderViewMode.REFLOW) ReaderViewMode.ORIGINAL else ReaderViewMode.REFLOW
            settingsRepository.setPreferredViewMode(next)
            it.copy(viewMode = next, isCropEditMode = false)
        }
    }

    fun setCropEditMode(enabled: Boolean) {
        _readerState.update { it.copy(isCropEditMode = enabled) }
    }

    fun saveCropMargins(margins: CropMargins) {
        val doc = _readerState.value.openDocument ?: return
        val entity = _readerState.value.openEntity ?: return
        viewModelScope.launch {
            documentRepository.saveCropMargins(doc.id, margins)
            documentRepository.clearOcrCache(doc.id)
            _readerState.update { it.copy(isCropEditMode = false) }
            openDocument(entity)
        }
    }

    fun reparseCurrentDocumentWithOcr() {
        val entity = _readerState.value.openEntity ?: return
        viewModelScope.launch {
            ttsManager.pause()
            _readerState.update { it.copy(audioJobStatus = "고정밀 한글 OCR 준비 중...") }
            val result = documentRepository.loadParsedDocument(
                entity = entity,
                forceOcr = true,
                onOcrProgress = { page, total ->
                    _readerState.update { it.copy(audioJobStatus = "고정밀 한글 OCR 인식 중... ($page/$total 페이지)") }
                }
            )
            result.onSuccess { parsed ->
                val queue = SpeechQueueBuilder.buildQueue(
                    document = parsed,
                    footnoteMode = ttsSettings.value.footnoteMode,
                    filterConfig = filterConfig.value,
                    announceFootnoteCue = ttsSettings.value.announceFootnoteCue
                )
                _readerState.update {
                    it.copy(
                        openDocument = parsed,
                        segments = queue,
                        audioJobStatus = "고정밀 한글 OCR 완료! (${queue.size}문장 인식 · 자동 저장됨)"
                    )
                }
                ttsManager.setQueue(queue, parsed.footnotes, startIndex = 0)
            }.onFailure { err ->
                _readerState.update {
                    it.copy(audioJobStatus = "OCR 인식 실패: ${err.message ?: "알 수 없는 오류"}")
                }
            }
        }
    }

    fun openNoteDialogForSegment(segment: SpeechSegment) {
        _readerState.update { it.copy(noteTargetSegment = segment) }
    }

    fun dismissNoteDialog() {
        _readerState.update { it.copy(noteTargetSegment = null) }
    }

    fun captureCurrentSentenceHighlight() {
        val doc = _readerState.value.openDocument ?: return
        val seg = _readerState.value.segments.getOrNull(playbackState.value.currentSegmentIndex) ?: return
        viewModelScope.launch {
            annotationDao.insert(
                AnnotationEntity(
                    documentId = doc.id,
                    paragraphIndex = seg.paragraphIndex,
                    sentenceIndex = seg.sentenceIndexInParagraph,
                    quoteText = seg.displayText,
                    colorName = HighlightColor.YELLOW.name
                )
            )
        }
    }

    fun saveAnnotation(segment: SpeechSegment, color: HighlightColor, noteText: String?) {
        val doc = _readerState.value.openDocument ?: return
        viewModelScope.launch {
            annotationDao.insert(
                AnnotationEntity(
                    documentId = doc.id,
                    paragraphIndex = segment.paragraphIndex,
                    sentenceIndex = segment.sentenceIndexInParagraph,
                    quoteText = segment.displayText,
                    colorName = color.name,
                    noteText = noteText?.trim()?.takeIf { it.isNotEmpty() }
                )
            )
            _readerState.update { it.copy(noteTargetSegment = null) }
        }
    }

    fun deleteAnnotation(item: AnnotationItem) {
        viewModelScope.launch {
            item.voiceMemoPath?.let { path -> runCatching { File(path).delete() } }
            annotationDao.deleteById(item.id)
        }
    }

    fun toggleVoiceMemoRecording() {
        val doc = _readerState.value.openDocument ?: return
        if (voiceMemoState.value.isRecording) {
            val result = voiceMemoManager.stopRecording()
            val anchor = voiceMemoAnchorSegment ?: _readerState.value.segments.getOrNull(playbackState.value.currentSegmentIndex)
            if (result != null && anchor != null) {
                val (path, durationMs) = result
                viewModelScope.launch {
                    annotationDao.insert(
                        AnnotationEntity(
                            documentId = doc.id,
                            paragraphIndex = anchor.paragraphIndex,
                            sentenceIndex = anchor.sentenceIndexInParagraph,
                            quoteText = anchor.displayText,
                            colorName = HighlightColor.BLUE.name,
                            voiceMemoPath = path,
                            voiceDurationMs = durationMs
                        )
                    )
                }
            }
            if (resumeTtsAfterVoiceMemo) {
                ttsManager.togglePlayPause()
            }
            voiceMemoAnchorSegment = null
            resumeTtsAfterVoiceMemo = false
        } else {
            resumeTtsAfterVoiceMemo = playbackState.value.isPlaying
            if (resumeTtsAfterVoiceMemo) {
                ttsManager.pause()
            }
            voiceMemoAnchorSegment = _readerState.value.segments.getOrNull(playbackState.value.currentSegmentIndex)
            voiceMemoManager.startRecording()
        }
    }

    fun togglePlayVoiceMemo(item: AnnotationItem) {
        val path = item.voiceMemoPath ?: return
        if (playbackState.value.isPlaying) {
            ttsManager.pause()
        }
        voiceMemoManager.togglePlayMemo(item.id, path)
    }

    fun buildAnnotationsExportFileName(format: NoteExportFormat): String {
        val doc = _readerState.value.openDocument ?: return "geulsum_notes.${format.extension}"
        return MarkdownExporter.buildSafeFileName(doc.title, format)
    }

    fun writeAnnotationsToUri(uri: Uri, format: NoteExportFormat) {
        val doc = _readerState.value.openDocument ?: return
        val content = MarkdownExporter.export(doc, currentAnnotations.value, format)
        val fileName = MarkdownExporter.buildSafeFileName(doc.title, format)
        val app = getApplication<Application>()
        viewModelScope.launch {
            val result = runCatching {
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("저장 경로를 열 수 없습니다.")
            }
            result.onSuccess {
                _readerState.update { it.copy(audioJobStatus = "노트 저장 완료: $fileName") }
            }.onFailure { err ->
                _readerState.update { it.copy(audioJobStatus = "노트 저장 실패: ${err.message ?: "알 수 없는 오류"}") }
            }
        }
    }

    fun shareAnnotationsExport(format: NoteExportFormat = NoteExportFormat.MARKDOWN) {
        val doc = _readerState.value.openDocument ?: return
        val content = MarkdownExporter.export(doc, currentAnnotations.value, format)
        val fileName = MarkdownExporter.buildSafeFileName(doc.title, format)
        val app = getApplication<Application>()
        runCatching {
            val exportDir = File(app.filesDir, "exports").apply { mkdirs() }
            val exportFile = File(exportDir, fileName)
            exportFile.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", exportFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = format.mimeType
                putExtra(Intent.EXTRA_SUBJECT, "${doc.title} - 글숨 노트")
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, content)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooserTitle = if (format == NoteExportFormat.MARKDOWN) "Markdown(.md) 파일 공유" else "텍스트(.txt) 파일 공유"
            val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(chooser)
        }.onFailure { err ->
            _readerState.update { it.copy(audioJobStatus = "노트 공유 실패: ${err.message ?: "알 수 없는 오류"}") }
        }
    }

    fun shareMarkdownExport() = shareAnnotationsExport(NoteExportFormat.MARKDOWN)

    fun cycleFootnoteMode() {
        val modes = FootnoteMode.entries
        val current = ttsSettings.value.footnoteMode
        val next = modes[(modes.indexOf(current) + 1) % modes.size]
        settingsRepository.updateFootnoteMode(next)
    }

    fun setFootnoteMode(mode: FootnoteMode) = settingsRepository.updateFootnoteMode(mode)

    fun cycleThemeMode() = settingsRepository.cycleThemeMode()
    fun setThemeMode(mode: ReaderThemeMode) = settingsRepository.setThemeMode(mode)
    fun setFontSizeSp(size: Float) = settingsRepository.setFontSizeSp(size)

    fun updateTtsSettings(transform: (TtsSettings) -> TtsSettings) {
        settingsRepository.updateTtsSettings(transform)
    }

    fun updateFilterConfig(transform: (SmartFilterConfig) -> SmartFilterConfig) {
        settingsRepository.updateFilterConfig(transform)
    }

    fun addPronunciationRule(pattern: String, replacement: String, isRegex: Boolean = false) {
        if (pattern.isBlank()) return
        viewModelScope.launch {
            pronunciationDao.insert(
                PronunciationRuleEntity(
                    pattern = pattern.trim(),
                    replacement = replacement.trim(),
                    isRegex = isRegex,
                    enabled = true
                )
            )
        }
    }

    fun deletePronunciationRule(rule: PronunciationRule) {
        viewModelScope.launch {
            pronunciationDao.delete(
                PronunciationRuleEntity(
                    id = rule.id,
                    pattern = rule.pattern,
                    replacement = rule.replacement,
                    isRegex = rule.isRegex,
                    enabled = rule.enabled
                )
            )
        }
    }

    fun checkForUpdates(manual: Boolean) {
        if (_updateState.value is UpdateUiState.Downloading) return
        updateCheckJob?.cancel()
        updateCheckJob = viewModelScope.launch {
            if (manual) {
                _updateState.value = UpdateUiState.Checking
            }
            val result = appUpdateManager.checkLatestRelease()
            result.onSuccess { checkResult ->
                settingsRepository.setLastUpdateCheckEpochMs(System.currentTimeMillis())
                when (checkResult) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        val tag = checkResult.info.versionTag
                        val skippedTag = settingsRepository.getSkippedUpdateTag()
                        if (!manual && skippedTag == tag) {
                            _updateState.value = UpdateUiState.Idle
                        } else {
                            val snoozed = !manual && settingsRepository.isUpdateSnoozed(tag)
                            _updateState.value = UpdateUiState.Available(
                                currentVersion = currentVersionName,
                                info = checkResult.info,
                                showDialog = manual || !snoozed
                            )
                        }
                    }

                    UpdateCheckResult.UpToDate -> {
                        _updateState.value = if (manual) {
                            UpdateUiState.UpToDate(
                                currentVersion = currentVersionName,
                                message = "현재 최신 버전(v$currentVersionName)을 사용 중입니다.",
                                showDialog = true
                            )
                        } else {
                            UpdateUiState.Idle
                        }
                    }

                    UpdateCheckResult.NoReleasePublished -> {
                        _updateState.value = if (manual) {
                            UpdateUiState.UpToDate(
                                currentVersion = currentVersionName,
                                message = "현재 최신 버전(v$currentVersionName)입니다. 아직 GitHub에 새 릴리스가 등록되지 않았습니다.",
                                showDialog = true
                            )
                        } else {
                            UpdateUiState.Idle
                        }
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                _updateState.value = if (manual) {
                    UpdateUiState.Error(
                        message = err.message ?: "업데이트 확인 중 네트워크 오류가 발생했습니다.",
                        releasePageUrl = appUpdateManager.releasesPageUrl,
                        showDialog = true
                    )
                } else {
                    UpdateUiState.Idle
                }
            }
        }
    }

    fun openUpdateDialog() {
        val current = _updateState.value
        if (current is UpdateUiState.Available) {
            _updateState.value = current.copy(showDialog = true)
        } else {
            checkForUpdates(manual = true)
        }
    }

    fun dismissUpdateDialog() {
        when (val current = _updateState.value) {
            is UpdateUiState.Available -> {
                settingsRepository.snoozeUpdate(
                    tag = current.info.versionTag,
                    durationMs = UPDATE_SNOOZE_DURATION_MS
                )
                _updateState.value = current.copy(showDialog = false)
            }
            is UpdateUiState.UpToDate,
            is UpdateUiState.Error,
            is UpdateUiState.ReadyToInstall -> _updateState.value = UpdateUiState.Idle
            else -> Unit
        }
    }

    fun skipUpdateVersion(versionTag: String) {
        settingsRepository.setSkippedUpdateTag(versionTag)
        _updateState.value = UpdateUiState.Idle
    }

    fun startUpdateDownload(info: AppUpdateInfo) {
        val targetUrl = info.apkDownloadUrl?.takeIf { it.isNotBlank() } ?: info.releasePageUrl
        openReleasePage(targetUrl)
        _updateState.value = UpdateUiState.Idle
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
    }

    fun proceedToInstallUpdate() {
        val ready = _updateState.value as? UpdateUiState.ReadyToInstall ?: return
        openReleasePage(ready.info.releasePageUrl)
        _updateState.value = UpdateUiState.Idle
    }

    fun onAppResumed() {
        val lastChecked = settingsRepository.getLastUpdateCheckEpochMs()
        if (System.currentTimeMillis() - lastChecked >= UPDATE_RECHECK_INTERVAL_MS) {
            checkForUpdates(manual = false)
        }
    }

    fun openReleasePage(url: String = appUpdateManager.releasesPageUrl) {
        val app = getApplication<Application>()
        runCatching { app.startActivity(appUpdateManager.buildOpenReleasesPageIntent(url)) }
    }

    private fun rebuildQueueIfOpen(tts: TtsSettings, filter: SmartFilterConfig) {
        val doc = _readerState.value.openDocument ?: return
        val currentSeg = _readerState.value.segments.getOrNull(playbackState.value.currentSegmentIndex)
        val anchorParagraph = currentSeg?.paragraphIndex ?: 0
        val anchorSentence = currentSeg?.sentenceIndexInParagraph ?: 0

        val rebuilt = SpeechQueueBuilder.buildQueue(
            document = doc,
            footnoteMode = tts.footnoteMode,
            filterConfig = filter,
            announceFootnoteCue = tts.announceFootnoteCue
        )
        if (rebuilt == _readerState.value.segments) return

        val mappedIndex = rebuilt.indexOfFirst {
            it.paragraphIndex == anchorParagraph && it.sentenceIndexInParagraph == anchorSentence && !it.isFootnote
        }.takeIf { it >= 0 }
            ?: rebuilt.indexOfFirst { it.paragraphIndex >= anchorParagraph }.takeIf { it >= 0 }
            ?: 0

        _readerState.update { it.copy(segments = rebuilt) }
        ttsManager.setQueue(rebuilt, doc.footnotes, startIndex = mappedIndex)
    }

    override fun onCleared() {
        flushReadingLog()
        super.onCleared()
        voiceMemoManager.release()
        // 백그라운드/화면 꺼짐 중 Activity 회수에도 낭독이 계속되도록 ttsManager는 Application 수명주기로 유지
    }

    companion object {
        private const val UPDATE_SNOOZE_DURATION_MS = 24L * 60L * 60L * 1000L
        private const val UPDATE_RECHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L
    }
}
