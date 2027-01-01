package com.myreader.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myreader.app.data.DocumentEntity
import com.myreader.app.data.ReadingStatsCalculator
import com.myreader.app.data.ReadingStatsSummary
import com.myreader.app.model.DocumentFormat
import com.myreader.app.model.ReaderThemeMode
import com.myreader.app.ui.theme.LocalReaderPalette
import com.myreader.app.ui.theme.PrismGradientColors
import com.myreader.app.update.UpdateUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    documents: List<DocumentEntity>,
    themeMode: ReaderThemeMode,
    isLoading: Boolean,
    loadingMessage: String? = null,
    errorMessage: String?,
    currentVersionName: String,
    updateState: UpdateUiState,
    readingStats: ReadingStatsSummary,
    onImportUri: (android.net.Uri) -> Unit,
    onOpenDocument: (DocumentEntity) -> Unit,
    onDeleteDocument: (DocumentEntity) -> Unit,
    onCycleTheme: () -> Unit,
    onDismissError: () -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onOpenReadingStats: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalReaderPalette.current

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportUri(uri)
        }
    }

    Scaffold(
        containerColor = palette.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.background,
                    titleContentColor = palette.ink
                ),
                title = {
                    Column {
                        Text(
                            text = "글숨",
                            fontWeight = FontWeight.Bold,
                            fontSize = 21.sp,
                            color = palette.ink
                        )
                        Text(
                            text = "논문과 책을 소리 내어 읽습니다.",
                            fontSize = 12.sp,
                            color = palette.mutedInk
                        )
                    }
                },
                actions = {
                    Surface(
                        onClick = onCycleTheme,
                        shape = RoundedCornerShape(16.dp),
                        color = palette.surface,
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Contrast,
                                contentDescription = "테마 변경",
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = themeMode.labelKo,
                                fontSize = 12.sp,
                                color = palette.ink,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Surface(
                        onClick = onOpenReadingStats,
                        shape = RoundedCornerShape(16.dp),
                        color = palette.surface,
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.BarChart,
                                contentDescription = "독서 기록",
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(16.dp),
                        color = palette.surface,
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "설정",
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            FileUploadBottomBar(
                onClick = {
                    filePickerLauncher.launch(arrayOf("*/*"))
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (errorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .clickable { onDismissError() }
                    ) {
                        Text(
                            text = "$errorMessage (탭하여 닫기)",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "reading_stats_strip") {
                        ReadingStatsSummaryStrip(
                            summary = readingStats,
                            onClick = onOpenReadingStats
                        )
                    }
                    if (updateState is UpdateUiState.Available) {
                        item(key = "update_banner") {
                            UpdateAvailableBanner(
                                info = updateState.info,
                                onClick = onOpenUpdateDialog
                            )
                        }
                    }
                    if (themeMode == ReaderThemeMode.SEPIA && documents.isNotEmpty()) {
                        val heroDoc = documents.first()
                        item(key = "paper_hero") {
                            ContinueReadingHeroCard(
                                doc = heroDoc,
                                onClick = { onOpenDocument(heroDoc) }
                            )
                        }
                    }
                    item(key = "format_tip") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.footnoteSurface,
                            border = BorderStroke(1.dp, palette.footnoteBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "팁 · DOCX · HWPX · EPUB 전자책 파일을 올리면 PDF보다 원문·각주가 더욱 정확하게 인식됩니다.",
                                fontSize = 12.sp,
                                color = palette.ink,
                                lineHeight = 17.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }
                    items(documents, key = { it.id }) { doc ->
                        DocumentCard(
                            doc = doc,
                            onClick = { onOpenDocument(doc) },
                            onDelete = { onDeleteDocument(doc) }
                        )
                    }
                    item(key = "creator_credit") {
                        Spacer(Modifier.height(8.dp))
                        CreatorCreditCard(
                            currentVersionName = currentVersionName,
                            updateState = updateState,
                            onCheckUpdate = onCheckUpdate
                        )
                    }
                }
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.background.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = palette.accent)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = loadingMessage ?: "문서와 각주 구조를 분석하는 중...",
                            color = palette.ink,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadingStatsSummaryStrip(
    summary: ReadingStatsSummary,
    onClick: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val hasToday = summary.todayDurationSeconds > 0L || summary.todaySentenceCount > 0
    val summaryText = when {
        hasToday && summary.currentStreakDays > 0 ->
            "🔥 ${summary.currentStreakDays}일 연속 · 오늘 ${ReadingStatsCalculator.formatDurationKo(summary.todayDurationSeconds)} (${summary.todaySentenceCount}문장)"
        hasToday ->
            "오늘 ${ReadingStatsCalculator.formatDurationKo(summary.todayDurationSeconds)} (${summary.todaySentenceCount}문장)"
        summary.currentStreakDays > 0 ->
            "🔥 ${summary.currentStreakDays}일 연속 독서 중 · 오늘도 이어가기"
        else ->
            "오늘의 독서를 시작해 보세요"
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.divider),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.BarChart,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = summaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "기록",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.accent
            )
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun FileUploadBottomBar(
    onClick: () -> Unit
) {
    val palette = LocalReaderPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        palette.background.copy(alpha = 0f),
                        palette.background.copy(alpha = 0.92f),
                        palette.background
                    )
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(20.dp),
            color = palette.accent,
            contentColor = palette.onAccent,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(Brush.horizontalGradient(PrismGradientColors))
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.onAccent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "📄",
                            fontSize = 20.sp
                        )
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "파일 올리기",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.onAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "PDF, DOCX, HWPX, EPUB, MD, 텍스트 파일 가능",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.onAccent.copy(alpha = 0.84f),
                            lineHeight = 14.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.width(10.dp))

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(palette.onAccent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "파일 올리기",
                            tint = palette.onAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentCard(
    doc: DocumentEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val format = runCatching { DocumentFormat.valueOf(doc.format) }.getOrDefault(DocumentFormat.SAMPLE)
    val progress = if (doc.totalSegments > 0) {
        ((doc.lastSegmentIndex + 1).toFloat() / doc.totalSegments.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = palette.surfaceElevated),
        border = BorderStroke(1.dp, palette.divider),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (format) {
                            DocumentFormat.PDF -> Icons.Default.PictureAsPdf
                            DocumentFormat.DOCX, DocumentFormat.HWPX, DocumentFormat.MARKDOWN, DocumentFormat.TXT -> Icons.Default.Description
                            DocumentFormat.EPUB -> Icons.Default.MenuBook
                            DocumentFormat.SAMPLE -> Icons.Default.Headphones
                        },
                        contentDescription = null,
                        tint = palette.accent
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = palette.accent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = when (format) {
                                    DocumentFormat.PDF -> "PDF · ${doc.pageCount}p"
                                    DocumentFormat.DOCX -> "DOCX"
                                    DocumentFormat.HWPX -> "HWPX"
                                    DocumentFormat.EPUB -> "EPUB · ${doc.pageCount}장"
                                    DocumentFormat.MARKDOWN -> "MD"
                                    DocumentFormat.TXT -> "TXT"
                                    DocumentFormat.SAMPLE -> "체험 샘플"
                                },
                                color = palette.accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (doc.totalSegments > 0) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${(progress * 100).toInt()}% 읽음",
                                fontSize = 11.sp,
                                color = palette.mutedInk
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    Text(
                        text = doc.title,
                        color = palette.ink,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (format != DocumentFormat.SAMPLE) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "삭제",
                            tint = palette.mutedInk
                        )
                    }
                }
            }

            if (doc.totalSegments > 0) {
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.surface)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Brush.horizontalGradient(PrismGradientColors))
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingHeroCard(
    doc: DocumentEntity,
    onClick: () -> Unit
) {
    val progress = if (doc.totalSegments > 0) {
        ((doc.lastSegmentIndex + 1).toFloat() / doc.totalSegments.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF172554), Color(0xFF312E81), Color(0xFF4338CA))
                    )
                )
                .padding(18.dp)
        ) {
            Text(
                text = "계속 읽기",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFC7D2FE)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = doc.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (doc.totalSegments > 0) "${(progress * 100).toInt()}% 진행 · 탭하여 바로 듣기" else "탭하여 바로 읽기 시작",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.78f)
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.2f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceAtLeast(0.05f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Brush.horizontalGradient(PrismGradientColors))
                )
            }
        }
    }
}

@Composable
fun CreatorCreditCard(
    currentVersionName: String,
    updateState: UpdateUiState = UpdateUiState.Idle,
    onCheckUpdate: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalReaderPalette.current
    val context = LocalContext.current
    val isChecking = updateState is UpdateUiState.Checking
    val availableUpdate = updateState as? UpdateUiState.Available

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.divider),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Brush.horizontalGradient(PrismGradientColors))
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "글숨 · 논문과 책을 소리 내어 읽습니다.",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.ink
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.divider)
                ) {
                    Text(
                        text = "v$currentVersionName",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.mutedInk,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "제작 · 성균관대학교 국어국문학과 노대원 교수",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = palette.mutedInk
            )
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        runCatching {
                            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:novum@skku.edu"))
                            context.startActivity(intent)
                        }
                    }
                    .padding(vertical = 3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Email,
                    contentDescription = "이메일",
                    tint = palette.accent,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "novum@skku.edu",
                    fontSize = 12.sp,
                    color = palette.accent,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://daewonnoh.github.io/"))
                            context.startActivity(intent)
                        }
                    }
                    .padding(vertical = 3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Language,
                    contentDescription = "웹페이지",
                    tint = palette.accent,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "https://daewonnoh.github.io/",
                    fontSize = 12.sp,
                    color = palette.accent,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://daewonnoh.github.io/geulsum/"))
                            context.startActivity(intent)
                        }
                    }
                    .padding(vertical = 3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Language,
                    contentDescription = "글숨 웹페이지",
                    tint = palette.accent,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "글숨 웹페이지 · daewonnoh.github.io/geulsum",
                    fontSize = 12.sp,
                    color = palette.accent,
                    fontWeight = FontWeight.Medium
                )
            }

            if (onCheckUpdate != null) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    onClick = { if (!isChecking) onCheckUpdate() },
                    shape = RoundedCornerShape(10.dp),
                    color = if (availableUpdate != null) palette.accent else palette.surface,
                    border = BorderStroke(
                        1.dp,
                        if (availableUpdate != null) palette.accent else palette.divider
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isChecking) {
                            CircularProgressIndicator(
                                color = palette.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "업데이트 확인 중...",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.ink
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.SystemUpdate,
                                contentDescription = null,
                                tint = if (availableUpdate != null) palette.onAccent else palette.accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (availableUpdate != null) {
                                    "새 버전 v${availableUpdate.info.versionName} 업데이트"
                                } else {
                                    "업데이트 확인"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (availableUpdate != null) palette.onAccent else palette.ink
                            )
                        }
                    }
                }
            }
        }
    }
}
