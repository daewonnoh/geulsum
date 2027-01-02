package com.myreader.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myreader.app.audio.VoiceMemoState
import com.myreader.app.model.AnnotationItem
import com.myreader.app.model.CropMargins
import com.myreader.app.model.DocumentFormat
import com.myreader.app.model.FootnoteItem
import com.myreader.app.model.HighlightColor
import com.myreader.app.model.ParagraphBlock
import com.myreader.app.model.ParsedDocument
import com.myreader.app.model.ReaderThemeMode
import com.myreader.app.model.ReaderViewMode
import com.myreader.app.model.SleepTimerMode
import com.myreader.app.model.SpeechLanguage
import com.myreader.app.model.SpeechSegment
import com.myreader.app.model.TtsSettings
import com.myreader.app.tts.PlaybackState
import com.myreader.app.ui.theme.LocalReaderPalette
import com.myreader.app.ui.theme.PrismGradientColors
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    document: ParsedDocument,
    segments: List<SpeechSegment>,
    playbackState: PlaybackState,
    ttsSettings: TtsSettings,
    themeMode: ReaderThemeMode,
    viewMode: ReaderViewMode,
    isCropEditMode: Boolean,
    cropMargins: CropMargins,
    annotations: List<AnnotationItem>,
    voiceMemoState: VoiceMemoState,
    noteTargetSegment: SpeechSegment?,
    fontSizeSp: Float,
    onChangeFontSize: (Float) -> Unit,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayFromSegment: (Int) -> Unit,
    onPrevSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onSeekToProgress: (Float) -> Unit,
    onJumpToParagraph: (Int) -> Unit,
    onSetSleepTimer: (SleepTimerMode) -> Unit,
    onCycleFootnoteMode: () -> Unit,
    onFootnoteChipClick: (String) -> Unit,
    onDismissFootnoteCard: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleViewMode: () -> Unit,
    onToggleCropEdit: () -> Unit,
    onSaveCropMargins: (CropMargins) -> Unit,
    onCaptureHighlight: () -> Unit,
    onToggleVoiceMemo: () -> Unit,
    onLongPressSegment: (SpeechSegment) -> Unit,
    onSaveNoteAnnotation: (SpeechSegment, HighlightColor, String?) -> Unit,
    onShareSegmentExternal: (SpeechSegment, Boolean) -> Unit,
    onDismissNoteDialog: () -> Unit,
    onOpenAnnotations: () -> Unit,
    onOpenSettings: () -> Unit,
    onCacheDocumentAudio: () -> Unit,
    onExportMp3: () -> Unit,
    onReparseWithOcr: () -> Unit,
    audioJobStatus: String?,
    onClearAudioJobStatus: () -> Unit,
    onSwitchToOfflineTts: () -> Unit,
    onClearStatusMessage: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val listState = rememberLazyListState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    // 현재 낭독 문장으로 페이지 넘김 자동 스크롤 (텍스트 모드)
    val currentSegment = segments.getOrNull(playbackState.currentSegmentIndex)
    LaunchedEffect(playbackState.currentSegmentIndex, viewMode) {
        if (viewMode == ReaderViewMode.REFLOW && currentSegment != null && !listState.isScrollInProgress) {
            // index 0은 reader_hint이므로 +1
            val targetItemIndex = (currentSegment.paragraphIndex + 1).coerceAtLeast(0)
            val layoutInfo = listState.layoutInfo
            val viewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(1)
            val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetItemIndex }
            if (itemInfo == null) {
                listState.animateScrollToItem(targetItemIndex, 0)
            } else {
                val paraLen = document.paragraphs.getOrNull(currentSegment.paragraphIndex)?.text?.length?.coerceAtLeast(1) ?: 1
                val relPos = (currentSegment.startOffset.toFloat() / paraLen.toFloat()).coerceIn(0f, 1f)
                val estY = itemInfo.offset + (itemInfo.size * relPos).toInt()
                val topBound = layoutInfo.viewportStartOffset + (viewportHeight * 0.08f).toInt()
                val bottomBound = layoutInfo.viewportStartOffset + (viewportHeight * 0.80f).toInt()
                if (estY > bottomBound || estY < topBound) {
                    val desiredOffset = ((itemInfo.size * relPos).toInt() - (viewportHeight * 0.14f).toInt()).coerceAtLeast(0)
                    listState.animateScrollToItem(targetItemIndex, desiredOffset)
                }
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = palette.surfaceElevated,
                drawerContentColor = palette.ink
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "논문 목차",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = palette.ink
                    )
                    Text(
                        text = "섹션을 탭하면 해당 위치부터 바로 읽습니다",
                        fontSize = 12.sp,
                        color = palette.mutedInk
                    )
                }
                HorizontalDivider(color = palette.divider)
                if (document.toc.isEmpty()) {
                    Text(
                        text = "감지된 목차 항목이 없습니다.",
                        color = palette.mutedInk,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    val activeTocIdx = document.toc.indexOfLast {
                        it.paragraphIndex <= (currentSegment?.paragraphIndex ?: -1)
                    }
                    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                        itemsIndexed(document.toc) { idx, entry ->
                            val isActiveToc = idx == activeTocIdx
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (isActiveToc) palette.footnoteSurface else Color.Transparent
                                    )
                                    .clickable {
                                        onJumpToParagraph(entry.paragraphIndex)
                                        scope.launch { drawerState.close() }
                                    }
                                    .padding(
                                        start = (16 + (entry.level - 1) * 14).dp,
                                        end = 16.dp,
                                        top = 11.dp,
                                        bottom = 11.dp
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = entry.title,
                                    color = if (isActiveToc) palette.accent else palette.ink,
                                    fontSize = if (entry.level == 1) 14.sp else 13.sp,
                                    fontWeight = if (isActiveToc || entry.level == 1) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isActiveToc) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "낭독 중",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.onAccent,
                                        modifier = Modifier
                                            .background(palette.accent, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                entry.pageIndex?.let { p ->
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "${p + 1}p",
                                        fontSize = 11.sp,
                                        color = palette.mutedInk
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) {
        Scaffold(
            containerColor = palette.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.background,
                        titleContentColor = palette.ink
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "서재로 돌아가기",
                                tint = palette.ink
                            )
                        }
                    },
                    title = {
                        Text(
                            text = document.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = palette.ink
                        )
                    },
                    actions = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.FormatListBulleted,
                                contentDescription = "목차",
                                tint = palette.ink
                            )
                        }
                        if (document.format == DocumentFormat.PDF ||
                            document.format == DocumentFormat.DOCX ||
                            document.format == DocumentFormat.HWPX ||
                            document.format == DocumentFormat.EPUB ||
                            document.format == DocumentFormat.MARKDOWN ||
                            document.format == DocumentFormat.TXT
                        ) {
                            Surface(
                                onClick = onToggleViewMode,
                                shape = RoundedCornerShape(14.dp),
                                color = palette.surface,
                                modifier = Modifier.padding(end = 2.dp)
                            ) {
                                Text(
                                    text = if (viewMode == ReaderViewMode.ORIGINAL) "원본" else "텍스트",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.ink,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                        IconButton(onClick = {
                            showSearchBar = !showSearchBar
                            if (!showSearchBar) searchQuery = ""
                        }) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "본문 검색",
                                tint = if (showSearchBar) palette.accent else palette.ink
                            )
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "더보기",
                                    tint = palette.ink
                                )
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                                shape = RoundedCornerShape(18.dp),
                                containerColor = palette.surfaceElevated,
                                border = BorderStroke(1.dp, palette.divider),
                                shadowElevation = 10.dp,
                                modifier = Modifier.widthIn(min = 256.dp, max = 292.dp)
                            ) {
                                // 상단 Prism 액센트 바 + 섹션 헤더
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 14.dp, vertical = 4.dp)
                                        .width(34.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Brush.horizontalGradient(PrismGradientColors))
                                )
                                Text(
                                    text = "문서 도구",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.mutedInk,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                                )

                                OverflowMenuRow(
                                    icon = Icons.Default.Bookmarks,
                                    iconTint = palette.accent,
                                    title = "하이라이트 · 메모 모아보기",
                                    subtitle = "형광펜 · 음성 메모 · MD/TXT 추출",
                                    badgeText = if (annotations.isNotEmpty()) "${annotations.size}건" else null,
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenAnnotations()
                                    }
                                )
                                OverflowMenuRow(
                                    icon = Icons.Default.FormatQuote,
                                    iconTint = Color(0xFF10B981),
                                    title = "각주 읽기 모드",
                                    subtitle = "탭하여 3가지 모드 전환",
                                    badgeText = ttsSettings.footnoteMode.shortLabelKo,
                                    onClick = {
                                        showOverflowMenu = false
                                        onCycleFootnoteMode()
                                    }
                                )
                                if (document.format == DocumentFormat.PDF) {
                                    OverflowMenuRow(
                                        icon = Icons.Default.DocumentScanner,
                                        iconTint = Color(0xFF0EA5E9),
                                        title = "한글 OCR 다시 읽기",
                                        subtitle = "깨진 글자 · 스캔 PDF 정밀 재인식",
                                        onClick = {
                                            showOverflowMenu = false
                                            onReparseWithOcr()
                                        }
                                    )
                                }
                                if (document.format == DocumentFormat.PDF && viewMode == ReaderViewMode.ORIGINAL) {
                                    OverflowMenuRow(
                                        icon = Icons.Default.Crop,
                                        iconTint = Color(0xFFF59E0B),
                                        title = if (isCropEditMode) "여백 자르기 닫기" else "PDF 여백 자르기",
                                        subtitle = "상하좌우 여백을 잘라 화면 확대",
                                        badgeText = if (isCropEditMode) "편집 중" else null,
                                        onClick = {
                                            showOverflowMenu = false
                                            onToggleCropEdit()
                                        }
                                    )
                                }

                                HorizontalDivider(
                                    color = palette.divider,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )

                                OverflowMenuRow(
                                    icon = Icons.Default.AudioFile,
                                    iconTint = Color(0xFF8B5CF6),
                                    title = "MP3 오디오 내보내기",
                                    subtitle = "전체 문서를 MP3 파일로 저장 · 공유",
                                    onClick = {
                                        showOverflowMenu = false
                                        onExportMp3()
                                    }
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    playbackState.activeFootnote?.let { fn ->
                        FloatingFootnoteCard(
                            footnote = fn,
                            onDismiss = onDismissFootnoteCard
                        )
                    }
                    audioJobStatus?.let { status ->
                        Surface(
                            color = palette.footnoteSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onClearAudioJobStatus() }
                        ) {
                            Text(
                                text = "$status (탭하여 닫기)",
                                color = palette.accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                    playbackState.statusMessage?.let { msg ->
                        Surface(
                            color = palette.accent.copy(alpha = 0.12f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onClearStatusMessage() }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = msg,
                                    color = palette.accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (msg.contains("Edge Neural") || msg.contains("오프라인")) {
                                    Spacer(Modifier.width(8.dp))
                                    Surface(
                                        onClick = onSwitchToOfflineTts,
                                        shape = RoundedCornerShape(10.dp),
                                        color = palette.accent
                                    ) {
                                        Text(
                                            text = "오프라인 전환",
                                            color = palette.onAccent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    BottomPlayerBar(
                        segments = segments,
                        playbackState = playbackState,
                        ttsSettings = ttsSettings,
                        themeMode = themeMode,
                        isRecordingVoiceMemo = voiceMemoState.isRecording,
                        onTogglePlayPause = onTogglePlayPause,
                        onPrevSentence = onPrevSentence,
                        onNextSentence = onNextSentence,
                        onSeekToProgress = onSeekToProgress,
                        onOpenSleepTimer = { showSleepTimerDialog = true },
                        onCycleSpeed = onCycleSpeed,
                        onCaptureHighlight = onCaptureHighlight,
                        onToggleVoiceMemo = onToggleVoiceMemo,
                        onOpenSettings = onOpenSettings
                    )
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showSearchBar) {
                    val searchResults = remember(searchQuery, segments) {
                        val q = searchQuery.trim()
                        if (q.isEmpty()) emptyList()
                        else segments.mapIndexedNotNull { idx, seg ->
                            if (!seg.isFootnote && seg.displayText.contains(q, ignoreCase = true)) idx to seg else null
                        }.take(30)
                    }
                    Surface(
                        color = palette.surfaceElevated,
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("문서 내 키워드 검색...", fontSize = 13.sp) },
                                singleLine = true,
                                trailingIcon = {
                                    IconButton(onClick = {
                                        searchQuery = ""
                                        showSearchBar = false
                                    }) {
                                        Icon(Icons.Default.Close, contentDescription = "검색 닫기")
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (searchQuery.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                if (searchResults.isEmpty()) {
                                    Text("일치하는 문장이 없습니다.", fontSize = 12.sp, color = palette.mutedInk)
                                } else {
                                    LazyColumn(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height((searchResults.size.coerceAtMost(4) * 52).dp)
                                    ) {
                                        itemsIndexed(searchResults) { _, (segIdx, seg) ->
                                            Text(
                                                text = "[문단 ${seg.paragraphIndex + 1}] ${seg.displayText}",
                                                fontSize = 12.sp,
                                                color = palette.ink,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        onPlayFromSegment(segIdx)
                                                        showSearchBar = false
                                                    }
                                                    .padding(vertical = 6.dp)
                                            )
                                            HorizontalDivider(color = palette.divider)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (viewMode == ReaderViewMode.ORIGINAL && document.format == DocumentFormat.PDF) {
                        PdfOriginalPageView(
                            document = document,
                            segments = segments,
                            currentSegmentIndex = playbackState.currentSegmentIndex,
                            annotations = annotations,
                            cropMargins = cropMargins,
                            isCropEditMode = isCropEditMode,
                            onDoubleTapSegment = onPlayFromSegment,
                            onLongPressSegment = onLongPressSegment,
                            onSaveCropMargins = onSaveCropMargins,
                            onCancelCropEdit = onToggleCropEdit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (viewMode == ReaderViewMode.ORIGINAL &&
                        (document.format == DocumentFormat.DOCX ||
                            document.format == DocumentFormat.HWPX ||
                            document.format == DocumentFormat.EPUB ||
                            document.format == DocumentFormat.MARKDOWN ||
                            document.format == DocumentFormat.TXT)
                    ) {
                        DocxOriginalView(
                            document = document,
                            segments = segments,
                            currentSegmentIndex = playbackState.currentSegmentIndex,
                            annotations = annotations,
                            fontSizeSp = fontSizeSp,
                            isPlaying = playbackState.isPlaying,
                            onDoubleTapSegment = onPlayFromSegment,
                            onLongPressSegment = onLongPressSegment,
                            onFootnoteClick = onFootnoteChipClick,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        val latestFontSize by rememberUpdatedState(fontSizeSp)
                        val latestOnChangeFontSize by rememberUpdatedState(onChangeFontSize)
                        var showFontSizeBadge by remember { mutableStateOf(false) }
                        var badgeToken by remember { mutableStateOf(0) }

                        LaunchedEffect(badgeToken) {
                            if (badgeToken > 0) {
                                showFontSizeBadge = true
                                kotlinx.coroutines.delay(1100L)
                                showFontSizeBadge = false
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        var currentSize = latestFontSize
                                        var didPinch = false
                                        do {
                                            val event = awaitPointerEvent()
                                            val pressedCount = event.changes.count { it.pressed }
                                            if (pressedCount >= 2) {
                                                val zoom = event.calculateZoom()
                                                if (kotlin.math.abs(zoom - 1f) > 0.005f) {
                                                    didPinch = true
                                                    currentSize = (currentSize * zoom).coerceIn(13f, 32f)
                                                    latestOnChangeFontSize(currentSize)
                                                    badgeToken++
                                                }
                                                event.changes.forEach { it.consume() }
                                            } else if (didPinch) {
                                                event.changes.forEach { it.consume() }
                                            }
                                        } while (event.changes.any { it.pressed })
                                    }
                                }
                        ) {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(
                                    start = if (themeMode == ReaderThemeMode.SEPIA) 22.dp else 18.dp,
                                    end = if (themeMode == ReaderThemeMode.SEPIA) 22.dp else 18.dp,
                                    top = 8.dp,
                                    bottom = 28.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                item(key = "reader_hint") {
                                    Text(
                                        text = "더블탭: 바로 듣기 · 길게 누르기: 메모/AI 질문 · 두 손가락: 글자 크기 · 총 ${segments.size}문장",
                                        fontSize = 12.sp,
                                        color = palette.mutedInk,
                                        modifier = Modifier.padding(bottom = 6.dp)
                                    )
                                }

                                itemsIndexed(document.paragraphs, key = { _, para -> "para_${para.index}" }) { _, para ->
                                    val paraSegmentsWithIdx = remember(segments, para.index) {
                                        segments.mapIndexedNotNull { idx, seg ->
                                            if (seg.paragraphIndex == para.index && !seg.isFootnote) idx to seg else null
                                        }
                                    }
                                    val paraAnnotations = remember(annotations, para.index) {
                                        annotations.filter { it.paragraphIndex == para.index }
                                    }
                                    ParagraphRow(
                                        paragraph = para,
                                        paraSegmentsWithIdx = paraSegmentsWithIdx,
                                        currentSegment = currentSegment,
                                        paraAnnotations = paraAnnotations,
                                        fontSizeSp = fontSizeSp,
                                        onDoubleTapSegment = onPlayFromSegment,
                                        onLongPressSegment = onLongPressSegment,
                                        onFootnoteChipClick = onFootnoteChipClick
                                    )
                                }
                            }

                            androidx.compose.animation.AnimatedVisibility(
                                visible = showFontSizeBadge,
                                enter = fadeIn(),
                                exit = fadeOut(),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = palette.ink.copy(alpha = 0.82f),
                                    shadowElevation = 4.dp
                                ) {
                                    Text(
                                        text = "글자 크기 ${kotlin.math.round(fontSizeSp).toInt()}pt",
                                        color = palette.background,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(
            currentMode = playbackState.sleepTimerMode,
            onDismiss = { showSleepTimerDialog = false },
            onSelect = { mode ->
                onSetSleepTimer(mode)
                showSleepTimerDialog = false
            }
        )
    }

    if (noteTargetSegment != null) {
        AnnotationDialog(
            segment = noteTargetSegment,
            onDismiss = onDismissNoteDialog,
            onSave = { color, note -> onSaveNoteAnnotation(noteTargetSegment, color, note) },
            onShareExternal = { askAi -> onShareSegmentExternal(noteTargetSegment, askAi) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParagraphRow(
    paragraph: ParagraphBlock,
    paraSegmentsWithIdx: List<Pair<Int, SpeechSegment>>,
    currentSegment: SpeechSegment?,
    paraAnnotations: List<AnnotationItem>,
    fontSizeSp: Float,
    onDoubleTapSegment: (Int) -> Unit,
    onLongPressSegment: (SpeechSegment) -> Unit,
    onFootnoteChipClick: (String) -> Unit
) {
    val palette = LocalReaderPalette.current
    val isCurrentPara = currentSegment?.paragraphIndex == paragraph.index
    var textLayoutResult by remember(paragraph.index) { mutableStateOf<TextLayoutResult?>(null) }

    val annotatedText = remember(paragraph.text, paraSegmentsWithIdx, currentSegment, paraAnnotations, palette) {
        buildAnnotatedString {
            append(paragraph.text)
            val len = paragraph.text.length

            // 1. 사용자 하이라이트 적용
            for (ann in paraAnnotations) {
                val seg = paraSegmentsWithIdx.firstOrNull {
                    it.second.sentenceIndexInParagraph == ann.sentenceIndex
                }?.second
                if (seg != null) {
                    val s = seg.startOffset.coerceIn(0, len)
                    val e = seg.endOffset.coerceIn(s, len)
                    if (e > s) {
                        addStyle(
                            style = SpanStyle(background = Color(ann.color.hex).copy(alpha = 0.28f)),
                            start = s,
                            end = e
                        )
                    }
                }
            }

            // 2. 현재 낭독 중인 문장 하이라이트 (최우선)
            if (isCurrentPara && currentSegment != null) {
                val targetSeg = if (currentSegment.isFootnote) {
                    paraSegmentsWithIdx.firstOrNull {
                        it.second.sentenceIndexInParagraph == currentSegment.sentenceIndexInParagraph
                    }?.second
                } else {
                    currentSegment
                }
                if (targetSeg != null) {
                    val s = targetSeg.startOffset.coerceIn(0, len)
                    val e = targetSeg.endOffset.coerceIn(s, len)
                    if (e > s) {
                        val bg = if (currentSegment.isFootnote) palette.footnoteSurface else palette.activeHighlight
                        addStyle(
                            style = SpanStyle(background = bg),
                            start = s,
                            end = e
                        )
                    }
                }
            }
        }
    }

    val effectiveFontSize = when {
        paragraph.isHeading && paragraph.headingLevel == 1 -> (fontSizeSp + 3f).sp
        paragraph.isHeading -> (fontSizeSp + 1.5f).sp
        else -> fontSizeSp.sp
    }

    val textColor = when {
        paragraph.isReferenceSection && !isCurrentPara -> palette.mutedInk
        else -> palette.ink
    }

    val footnoteRefs = remember(paraSegmentsWithIdx) {
        paraSegmentsWithIdx.flatMap { it.second.footnoteRefs }.distinct()
    }

    fun findSegmentAtOffset(charOffset: Int): Pair<Int, SpeechSegment>? {
        if (paraSegmentsWithIdx.isEmpty()) return null
        return paraSegmentsWithIdx.firstOrNull { (_, seg) ->
            charOffset in seg.startOffset..seg.endOffset
        } ?: paraSegmentsWithIdx.minByOrNull { (_, seg) ->
            val mid = (seg.startOffset + seg.endOffset) / 2
            kotlin.math.abs(mid - charOffset)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = if (paragraph.isHeading) 10.dp else 2.dp,
                bottom = 4.dp
            )
    ) {
        Text(
            text = annotatedText,
            color = textColor,
            fontSize = effectiveFontSize,
            lineHeight = (effectiveFontSize.value * 1.6f).sp,
            fontWeight = if (paragraph.isHeading) FontWeight.Bold else FontWeight.Normal,
            onTextLayout = { textLayoutResult = it },
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(paragraph.index, paraSegmentsWithIdx) {
                    detectTapGestures(
                        onDoubleTap = { tapOffset ->
                            val layout = textLayoutResult ?: return@detectTapGestures
                            val charIdx = layout.getOffsetForPosition(tapOffset)
                            val hit = findSegmentAtOffset(charIdx)
                            if (hit != null) {
                                onDoubleTapSegment(hit.first)
                            }
                        },
                        onLongPress = { tapOffset ->
                            val layout = textLayoutResult ?: return@detectTapGestures
                            val charIdx = layout.getOffsetForPosition(tapOffset)
                            val hit = findSegmentAtOffset(charIdx)
                            if (hit != null) {
                                onLongPressSegment(hit.second)
                            }
                        }
                    )
                }
        )

        if (footnoteRefs.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (fnNum in footnoteRefs) {
                    Surface(
                        onClick = { onFootnoteChipClick(fnNum) },
                        shape = RoundedCornerShape(12.dp),
                        color = palette.footnoteSurface,
                        border = BorderStroke(1.dp, palette.footnoteBorder)
                    ) {
                        Text(
                            text = "각주 $fnNum 듣기",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingFootnoteCard(
    footnote: FootnoteItem,
    onDismiss: () -> Unit
) {
    val palette = LocalReaderPalette.current
    Surface(
        color = palette.footnoteSurface,
        border = BorderStroke(1.dp, palette.footnoteBorder),
        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "각주 ${footnote.number}번 낭독 중",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.accent
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = footnote.text,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = palette.ink,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "닫기",
                    tint = palette.mutedInk,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun OverflowMenuRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String? = null,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    val palette = LocalReaderPalette.current
    DropdownMenuItem(
        onClick = onClick,
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(iconTint.copy(alpha = 0.16f))
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            fontSize = 11.sp,
                            color = palette.mutedInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (badgeText != null) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = iconTint.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = badgeText,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = iconTint,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun BottomPlayerBar(
    segments: List<SpeechSegment>,
    playbackState: PlaybackState,
    ttsSettings: TtsSettings,
    themeMode: ReaderThemeMode,
    isRecordingVoiceMemo: Boolean,
    onTogglePlayPause: () -> Unit,
    onPrevSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onSeekToProgress: (Float) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCaptureHighlight: () -> Unit,
    onToggleVoiceMemo: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val total = segments.size.coerceAtLeast(1)
    val currentDisplay = (playbackState.currentSegmentIndex + 1).coerceIn(1, total)
    val progress = currentDisplay.toFloat() / total.toFloat()
    val currentSeg = segments.getOrNull(playbackState.currentSegmentIndex)
    var isDraggingSeek by remember { mutableStateOf(false) }
    var dragSeekValue by remember { mutableStateOf(progress) }
    val displayProgress = if (isDraggingSeek) dragSeekValue else progress

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Surface(
            color = palette.surfaceElevated.copy(alpha = 0.96f),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.18f)),
            shadowElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(palette.surface)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(displayProgress)
                            .height(3.dp)
                            .background(Brush.horizontalGradient(PrismGradientColors))
                    )
                }

                Slider(
                    value = displayProgress,
                    onValueChange = { v ->
                        isDraggingSeek = true
                        dragSeekValue = v
                    },
                    onValueChangeFinished = {
                        isDraggingSeek = false
                        onSeekToProgress(dragSeekValue)
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = Color.Transparent,
                        inactiveTrackColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .padding(horizontal = 10.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "$currentDisplay / ${segments.size} 문장",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.mutedInk
                        )
                        if (themeMode == ReaderThemeMode.DARK && playbackState.isPlaying) {
                            Spacer(Modifier.width(8.dp))
                            PrismMiniEqualizer()
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val timerLabel = when {
                            playbackState.sleepTimerRemainingSec != null -> {
                                val sec = playbackState.sleepTimerRemainingSec
                                String.format(Locale.US, "%d:%02d", sec / 60, sec % 60)
                            }
                            playbackState.sleepTimerMode == SleepTimerMode.END_OF_PARAGRAPH -> "문단 끝"
                            playbackState.sleepTimerMode == SleepTimerMode.END_OF_CHAPTER -> "챕터 끝"
                            else -> null
                        }
                        Surface(
                            onClick = onOpenSleepTimer,
                            shape = RoundedCornerShape(12.dp),
                            color = if (timerLabel != null) palette.accent.copy(alpha = 0.18f) else palette.surface
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Bedtime,
                                    contentDescription = "취침 타이머",
                                    tint = if (timerLabel != null) palette.accent else palette.mutedInk,
                                    modifier = Modifier.size(14.dp)
                                )
                                if (timerLabel != null) {
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = timerLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.accent
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = onCaptureHighlight,
                            shape = RoundedCornerShape(12.dp),
                            color = palette.surface
                        ) {
                            Icon(
                                imageVector = Icons.Default.BookmarkAdd,
                                contentDescription = "방금 문장 하이라이트",
                                tint = palette.accent,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .size(16.dp)
                            )
                        }

                        Surface(
                            onClick = onToggleVoiceMemo,
                            shape = RoundedCornerShape(12.dp),
                            color = if (isRecordingVoiceMemo) Color(0xFFD32F2F) else palette.surface
                        ) {
                            Icon(
                                imageVector = if (isRecordingVoiceMemo) Icons.Default.Stop else Icons.Default.Mic,
                                contentDescription = if (isRecordingVoiceMemo) "음성 메모 녹음 중지" else "원터치 음성 메모",
                                tint = if (isRecordingVoiceMemo) Color.White else palette.accent,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .size(16.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onCycleSpeed,
                        shape = RoundedCornerShape(16.dp),
                        color = palette.surface,
                        modifier = Modifier.height(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = String.format(Locale.US, "%.2fx", ttsSettings.speechRate)
                                    .replace(".00x", ".0x")
                                    .replace("0x", "x"),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onPrevSentence,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = "이전 문장",
                            tint = palette.ink,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Surface(
                        onClick = onTogglePlayPause,
                        shape = CircleShape,
                        color = palette.accent,
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (playbackState.isPlaying) "일시정지" else "재생",
                                tint = palette.onAccent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onNextSentence,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "다음 문장",
                            tint = palette.ink,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Surface(
                        onClick = onOpenSettings,
                        shape = CircleShape,
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.28f)),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "성우 및 스마트 필터 설정",
                                tint = palette.accent,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrismMiniEqualizer() {
    val transition = rememberInfiniteTransition(label = "prism_eq")
    val bars = listOf(
        Color(0xFF22D3EE) to 520,
        Color(0xFF34D399) to 680,
        Color(0xFFFACC15) to 460,
        Color(0xFFFB923C) to 620,
        Color(0xFFF472B6) to 540,
        Color(0xFFA78BFA) to 700,
        Color(0xFF60A5FA) to 490
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(12.dp)
    ) {
        bars.forEachIndexed { idx, (color, dur) ->
            val h by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(dur, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "eq_$idx"
            )
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height((12f * h).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}

@Composable
private fun SleepTimerDialog(
    currentMode: SleepTimerMode,
    onDismiss: () -> Unit,
    onSelect: (SleepTimerMode) -> Unit
) {
    val palette = LocalReaderPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        title = {
            Text("취침 타이머", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = palette.ink)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SleepTimerMode.entries.forEach { mode ->
                    val selected = mode == currentMode
                    Surface(
                        onClick = { onSelect(mode) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) palette.accent.copy(alpha = 0.16f) else palette.surface,
                        border = if (selected) BorderStroke(1.dp, palette.accent) else null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = mode.labelKo,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) palette.accent else palette.ink,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("닫기")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnnotationDialog(
    segment: SpeechSegment,
    onDismiss: () -> Unit,
    onSave: (HighlightColor, String?) -> Unit,
    onShareExternal: (askAi: Boolean) -> Unit
) {
    val palette = LocalReaderPalette.current
    var selectedColor by remember { mutableStateOf(HighlightColor.YELLOW) }
    var noteText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        title = {
            Text("하이라이트 · 메모 · 외부 질문", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = palette.ink)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = segment.displayText,
                    fontSize = 13.sp,
                    color = palette.mutedInk,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = { onShareExternal(false) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("사전 · 공유", fontSize = 12.sp)
                    }
                    Button(
                        onClick = { onShareExternal(true) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("AI 앱에 질문", fontSize = 12.sp)
                    }
                }
                HorizontalDivider(color = palette.divider)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HighlightColor.entries.forEach { color ->
                        FilterChip(
                            selected = selectedColor == color,
                            onClick = { selectedColor = color },
                            label = { Text(color.labelKo, fontSize = 12.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("메모 (선택)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(selectedColor, noteText) },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent)
            ) {
                Text("저장")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("취소")
            }
        }
    )
}
