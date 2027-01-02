package com.myreader.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.myreader.app.data.NoteExportFormat
import com.myreader.app.ui.AnnotationsBottomSheet
import com.myreader.app.ui.AppUpdateDialogHost
import com.myreader.app.ui.LibraryScreen
import com.myreader.app.ui.MainViewModel
import com.myreader.app.ui.OnboardingScreen
import com.myreader.app.ui.ReaderScreen
import com.myreader.app.ui.ReadingStatsScreen
import com.myreader.app.ui.SettingsBottomSheet
import com.myreader.app.ui.theme.GeulsumTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: MainViewModel = viewModel()
            val documents by vm.documents.collectAsState()
            val readerState by vm.readerState.collectAsState()
            val playbackState by vm.playbackState.collectAsState()
            val ttsSettings by vm.ttsSettings.collectAsState()
            val filterConfig by vm.filterConfig.collectAsState()
            val pronunciationRules by vm.pronunciationRules.collectAsState()
            val themeMode by vm.themeMode.collectAsState()
            val fontSizeSp by vm.fontSizeSp.collectAsState()
            val annotations by vm.currentAnnotations.collectAsState()
            val cropMargins by vm.currentCropMargins.collectAsState()
            val voiceMemoState by vm.voiceMemoState.collectAsState()
            val updateState by vm.updateState.collectAsState()
            val supertonicModelState by vm.supertonicModelState.collectAsState()
            val supertonic2ModelState by vm.supertonic2ModelState.collectAsState()
            val hasSeenOnboarding by vm.hasSeenOnboarding.collectAsState()
            val readingStats by vm.readingStats.collectAsState()
            val dismissedReadingTip by vm.dismissedReadingTip.collectAsState()
            val dismissedFormatTip by vm.dismissedFormatTip.collectAsState()

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        vm.onAppResumed()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            val micPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    vm.toggleVoiceMemoRecording()
                }
            }

            GeulsumTheme(themeMode = themeMode) {
                val openDoc = readerState.openDocument
                if (!hasSeenOnboarding) {
                    OnboardingScreen(
                        themeMode = themeMode,
                        onFinish = vm::completeOnboarding
                    )
                } else if (readerState.showReadingStatsScreen) {
                    BackHandler { vm.closeReadingStats() }
                    ReadingStatsScreen(
                        summary = readingStats,
                        onBack = vm::closeReadingStats
                    )
                } else if (openDoc == null) {
                    LibraryScreen(
                        documents = documents,
                        themeMode = themeMode,
                        isLoading = readerState.isLoadingDocument,
                        loadingMessage = readerState.loadingMessage,
                        errorMessage = readerState.errorMessage,
                        currentVersionName = vm.currentVersionName,
                        updateState = updateState,
                        readingStats = readingStats,
                        dismissedReadingTip = dismissedReadingTip,
                        dismissedFormatTip = dismissedFormatTip,
                        onImportUri = vm::importDocument,
                        onOpenDocument = vm::openDocument,
                        onDeleteDocument = vm::deleteDocument,
                        onCycleTheme = vm::cycleThemeMode,
                        onDismissError = vm::clearMessages,
                        onDismissReadingTip = vm::dismissReadingTip,
                        onDismissFormatTip = vm::dismissFormatTip,
                        onRestoreTips = vm::restoreAllLibraryTips,
                        onCheckUpdate = { vm.checkForUpdates(manual = true) },
                        onOpenUpdateDialog = vm::openUpdateDialog,
                        onOpenReadingStats = vm::openReadingStats,
                        onOpenSettings = { vm.setShowSettingsSheet(true) }
                    )
                } else {
                    BackHandler { vm.closeDocument() }

                    ReaderScreen(
                        document = openDoc,
                        segments = readerState.segments,
                        playbackState = playbackState,
                        ttsSettings = ttsSettings,
                        themeMode = themeMode,
                        viewMode = readerState.viewMode,
                        isCropEditMode = readerState.isCropEditMode,
                        cropMargins = cropMargins,
                        annotations = annotations,
                        voiceMemoState = voiceMemoState,
                        noteTargetSegment = readerState.noteTargetSegment,
                        fontSizeSp = fontSizeSp,
                        onChangeFontSize = vm::setFontSizeSp,
                        onBack = vm::closeDocument,
                        onTogglePlayPause = vm::togglePlayPause,
                        onPlayFromSegment = vm::playFromSegment,
                        onPrevSentence = vm::prevSentence,
                        onNextSentence = vm::nextSentence,
                        onSeekToProgress = vm::seekToProgress,
                        onJumpToParagraph = vm::jumpToParagraph,
                        onSetSleepTimer = vm::setSleepTimer,
                        onCycleFootnoteMode = vm::cycleFootnoteMode,
                        onFootnoteChipClick = vm::onFootnoteChipClicked,
                        onDismissFootnoteCard = vm::dismissFootnoteCard,
                        onCycleSpeed = {
                            val presets = listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
                            val cur = ttsSettings.speechRate
                            val next = presets.firstOrNull { it > cur + 0.05f } ?: presets.first()
                            vm.updateTtsSettings { it.copy(speechRate = next) }
                        },
                        onToggleViewMode = vm::toggleViewMode,
                        onToggleCropEdit = { vm.setCropEditMode(!readerState.isCropEditMode) },
                        onSaveCropMargins = vm::saveCropMargins,
                        onCaptureHighlight = vm::captureCurrentSentenceHighlight,
                        onToggleVoiceMemo = {
                            val hasMic = ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) {
                                vm.toggleVoiceMemoRecording()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onLongPressSegment = vm::openNoteDialogForSegment,
                        onSaveNoteAnnotation = vm::saveAnnotation,
                        onShareSegmentExternal = vm::shareSegmentToExternal,
                        onDismissNoteDialog = vm::dismissNoteDialog,
                        onOpenAnnotations = { vm.setShowAnnotationsSheet(true) },
                        onOpenSettings = { vm.setShowSettingsSheet(true) },
                        onCacheDocumentAudio = vm::cacheCurrentDocumentAudio,
                        onExportMp3 = vm::exportCurrentDocumentToMp3,
                        onReparseWithOcr = vm::reparseCurrentDocumentWithOcr,
                        audioJobStatus = readerState.audioJobStatus,
                        onClearAudioJobStatus = vm::clearAudioJobStatus,
                        onSwitchToOfflineTts = vm::switchToOfflineSystemTts,
                        onClearStatusMessage = vm::clearMessages
                    )

                    if (readerState.showAnnotationsSheet) {
                        var pendingExportFormat by remember { mutableStateOf(NoteExportFormat.MARKDOWN) }
                        val exportSaveLauncher = rememberLauncherForActivityResult(
                            contract = ActivityResultContracts.CreateDocument("*/*")
                        ) { uri ->
                            if (uri != null) {
                                vm.writeAnnotationsToUri(uri, pendingExportFormat)
                            }
                        }
                        AnnotationsBottomSheet(
                            annotations = annotations,
                            voiceMemoState = voiceMemoState,
                            onDismiss = { vm.setShowAnnotationsSheet(false) },
                            onJumpToSentence = vm::jumpToSentence,
                            onTogglePlayVoiceMemo = vm::togglePlayVoiceMemo,
                            onDeleteAnnotation = vm::deleteAnnotation,
                            onSaveExport = { format ->
                                pendingExportFormat = format
                                exportSaveLauncher.launch(vm.buildAnnotationsExportFileName(format))
                            },
                            onShareExport = { format ->
                                vm.shareAnnotationsExport(format)
                            }
                        )
                    }
                }

                if (readerState.showSettingsSheet) {
                    SettingsBottomSheet(
                        playbackState = playbackState,
                        ttsSettings = ttsSettings,
                        filterConfig = filterConfig,
                        pronunciationRules = pronunciationRules,
                        themeMode = themeMode,
                        fontSizeSp = fontSizeSp,
                        currentVersionName = vm.currentVersionName,
                        updateState = updateState,
                        supertonicModelState = supertonicModelState,
                        supertonic2ModelState = supertonic2ModelState,
                        onDismiss = { vm.setShowSettingsSheet(false) },
                        onUpdateTts = vm::updateTtsSettings,
                        onUpdateFilter = vm::updateFilterConfig,
                        onPreviewVoice = vm::previewVoice,
                        onSetTheme = vm::setThemeMode,
                        onSetFontSize = vm::setFontSizeSp,
                        onAddRule = { p, r -> vm.addPronunciationRule(p, r) },
                        onDeleteRule = vm::deletePronunciationRule,
                        onCheckUpdate = { vm.checkForUpdates(manual = true) },
                        onDownloadSupertonic = vm::downloadSupertonicModels,
                        onCancelSupertonicDownload = vm::cancelSupertonicDownload,
                        onDeleteSupertonic = vm::deleteSupertonicModels,
                        onExportSupertonic = vm::exportSupertonicModels,
                        onDownloadSupertonic2 = vm::downloadSupertonic2Models,
                        onCancelSupertonic2Download = vm::cancelSupertonic2Download,
                        onDeleteSupertonic2 = vm::deleteSupertonic2Models,
                        onExportSupertonic2 = vm::exportSupertonic2Models
                    )
                }

                AppUpdateDialogHost(
                    updateState = updateState,
                    onDismiss = vm::dismissUpdateDialog,
                    onStartDownload = vm::startUpdateDownload,
                    onCancelDownload = vm::cancelUpdateDownload,
                    onSkipVersion = vm::skipUpdateVersion,
                    onProceedInstall = vm::proceedToInstallUpdate,
                    onOpenReleasePage = vm::openReleasePage
                )
            }
        }
    }
}
