package com.myreader.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myreader.app.data.DailyReadingStat
import com.myreader.app.data.DocumentReadingStat
import com.myreader.app.data.GrassCell
import com.myreader.app.data.ReadingStatsCalculator
import com.myreader.app.data.ReadingStatsSummary
import com.myreader.app.ui.theme.LocalReaderPalette
import com.myreader.app.ui.theme.PrismGradientColors

private enum class StatsMetric { TIME, SENTENCES }
private enum class StatsPeriod { WEEK_7, MONTH_30 }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingStatsScreen(
    summary: ReadingStatsSummary,
    onBack: () -> Unit
) {
    val palette = LocalReaderPalette.current
    var metric by remember { mutableStateOf(StatsMetric.TIME) }
    var period by remember { mutableStateOf(StatsPeriod.WEEK_7) }
    var showGrass by remember { mutableStateOf(false) }

    val chartItems = if (period == StatsPeriod.WEEK_7) summary.last7Days else summary.last30Days
    var selectedBarIndex by remember(period, chartItems.size) {
        mutableIntStateOf((chartItems.size - 1).coerceAtLeast(0))
    }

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
                            contentDescription = "뒤로 가기",
                            tint = palette.ink
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "독서 기록",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.ink
                        )
                        Text(
                            text = "총 ${ReadingStatsCalculator.formatDurationKo(summary.totalDurationSeconds)} · ${summary.totalSentenceCount}문장 누적",
                            fontSize = 12.sp,
                            color = palette.mutedInk
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            item(key = "summary_cards") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SummaryStatCard(
                        title = "오늘의 독서",
                        mainValue = ReadingStatsCalculator.formatDurationKo(summary.todayDurationSeconds),
                        subValue = "${summary.todaySentenceCount}문장 완독",
                        showFlame = false,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatCard(
                        title = "연속 독서",
                        mainValue = "${summary.currentStreakDays}일 연속",
                        subValue = "이번 달 ${ReadingStatsCalculator.formatDurationKo(summary.thisMonthDurationSeconds)}",
                        showFlame = summary.currentStreakDays > 0,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "bar_chart_card") {
                BarChartCard(
                    items = chartItems,
                    metric = metric,
                    period = period,
                    selectedIndex = selectedBarIndex.coerceIn(0, (chartItems.size - 1).coerceAtLeast(0)),
                    onSelectMetric = { metric = it },
                    onSelectPeriod = { period = it },
                    onSelectBar = { selectedBarIndex = it }
                )
            }

            item(key = "grass_calendar_card") {
                CollapsibleGrassCard(
                    cells = summary.grass12Weeks,
                    expanded = showGrass,
                    onToggle = { showGrass = !showGrass }
                )
            }

            item(key = "doc_stats_header") {
                Text(
                    text = "문서별 누적 기록",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.ink,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (summary.documentStats.isEmpty()) {
                item(key = "doc_stats_empty") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(1.dp, palette.divider),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "아직 기록된 독서 내역이 없습니다.\n문서를 열고 낭독을 시작하면 시간과 문장 수가 자동으로 기록됩니다.",
                            fontSize = 13.sp,
                            color = palette.mutedInk,
                            lineHeight = 20.sp,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                val maxDocSec = summary.documentStats.maxOfOrNull { it.durationSeconds }.let {
                    if (it == null || it <= 0L) 1L else it
                }
                items(summary.documentStats, key = { it.documentId }) { docStat ->
                    DocumentStatRowCard(
                        stat = docStat,
                        ratio = (docStat.durationSeconds.toFloat() / maxDocSec.toFloat()).coerceIn(0.05f, 1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryStatCard(
    title: String,
    mainValue: String,
    subValue: String,
    showFlame: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalReaderPalette.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.divider),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .width(28.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Brush.horizontalGradient(PrismGradientColors))
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                fontSize = 12.sp,
                color = palette.mutedInk,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showFlame) {
                    Icon(
                        imageVector = Icons.Default.LocalFireDepartment,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = mainValue,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = subValue,
                fontSize = 11.sp,
                color = palette.mutedInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BarChartCard(
    items: List<DailyReadingStat>,
    metric: StatsMetric,
    period: StatsPeriod,
    selectedIndex: Int,
    onSelectMetric: (StatsMetric) -> Unit,
    onSelectPeriod: (StatsPeriod) -> Unit,
    onSelectBar: (Int) -> Unit
) {
    val palette = LocalReaderPalette.current
    val selectedItem = items.getOrNull(selectedIndex)
    val maxVal = items.maxOfOrNull {
        if (metric == StatsMetric.TIME) it.durationSeconds else it.sentenceCount.toLong()
    }?.coerceAtLeast(1L) ?: 1L

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.divider),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToggleChip(
                        label = "시간",
                        selected = metric == StatsMetric.TIME,
                        onClick = { onSelectMetric(StatsMetric.TIME) }
                    )
                    ToggleChip(
                        label = "문장",
                        selected = metric == StatsMetric.SENTENCES,
                        onClick = { onSelectMetric(StatsMetric.SENTENCES) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToggleChip(
                        label = "7일",
                        selected = period == StatsPeriod.WEEK_7,
                        onClick = { onSelectPeriod(StatsPeriod.WEEK_7) }
                    )
                    ToggleChip(
                        label = "30일",
                        selected = period == StatsPeriod.MONTH_30,
                        onClick = { onSelectPeriod(StatsPeriod.MONTH_30) }
                    )
                }
            }

            if (selectedItem != null) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${selectedItem.shortDateLabel} (${selectedItem.dayLabelKo})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.ink
                        )
                        Text(
                            text = "${ReadingStatsCalculator.formatDurationKo(selectedItem.durationSeconds)} · ${selectedItem.sentenceCount}문장",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.accent
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                horizontalArrangement = Arrangement.spacedBy(if (period == StatsPeriod.WEEK_7) 8.dp else 2.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                items.forEachIndexed { idx, stat ->
                    val rawVal = if (metric == StatsMetric.TIME) stat.durationSeconds else stat.sentenceCount.toLong()
                    val fraction = if (rawVal <= 0L) 0.04f else (rawVal.toFloat() / maxVal.toFloat()).coerceIn(0.10f, 1f)
                    val isSelected = idx == selectedIndex
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable { onSelectBar(idx) }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(if (period == StatsPeriod.WEEK_7) 0.65f else 0.85f)
                                .fillMaxHeight(fraction * 0.82f)
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                .background(
                                    if (rawVal <= 0L) {
                                        Brush.verticalGradient(listOf(palette.divider, palette.divider))
                                    } else if (isSelected) {
                                        Brush.verticalGradient(PrismGradientColors)
                                    } else {
                                        Brush.verticalGradient(
                                            listOf(
                                                palette.accent.copy(alpha = 0.85f),
                                                palette.accent.copy(alpha = 0.45f)
                                            )
                                        )
                                    }
                                )
                        )
                        Spacer(Modifier.height(6.dp))
                        val label = when {
                            period == StatsPeriod.WEEK_7 -> stat.dayLabelKo
                            idx == 0 || idx == items.size / 2 || idx == items.lastIndex -> stat.shortDateLabel
                            else -> ""
                        }
                        Text(
                            text = label,
                            fontSize = if (period == StatsPeriod.WEEK_7) 11.sp else 9.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) palette.accent else palette.mutedInk,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalReaderPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) palette.accent else palette.surface
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) palette.onAccent else palette.mutedInk,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun CollapsibleGrassCard(
    cells: List<GrassCell>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val palette = LocalReaderPalette.current
    var selectedCell by remember(cells) { mutableStateOf(cells.lastOrNull()) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.divider),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = "📅", fontSize = 16.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (expanded) "12주 독서 잔디 접기" else "12주 독서 잔디 보기",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.ink
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = palette.mutedInk
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                ) {
                    val weeks = cells.chunked(7)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        weeks.forEach { week ->
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                week.forEach { cell ->
                                    val cellColor = when (cell.intensityLevel) {
                                        0 -> palette.surface
                                        1 -> palette.accent.copy(alpha = 0.25f)
                                        2 -> palette.accent.copy(alpha = 0.50f)
                                        3 -> palette.accent.copy(alpha = 0.75f)
                                        else -> palette.accent
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(cellColor)
                                            .clickable { selectedCell = cell }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val sel = selectedCell
                        Text(
                            text = if (sel != null) {
                                "${sel.dateKey} · ${ReadingStatsCalculator.formatDurationKo(sel.durationSeconds)} (${sel.sentenceCount}문장)"
                            } else {
                                "칸을 탭해 날짜별 기록 확인"
                            },
                            fontSize = 11.sp,
                            color = palette.mutedInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text("적음", fontSize = 10.sp, color = palette.mutedInk)
                            listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { alpha ->
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            if (alpha == 0f) palette.surface else palette.accent.copy(alpha = alpha)
                                        )
                                )
                            }
                            Text("많음", fontSize = 10.sp, color = palette.mutedInk)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentStatRowCard(
    stat: DocumentReadingStat,
    ratio: Float
) {
    val palette = LocalReaderPalette.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.divider),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = palette.accent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (stat.format == "MARKDOWN") "MD" else stat.format,
                        color = palette.accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stat.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "총 ${ReadingStatsCalculator.formatDurationKo(stat.durationSeconds)} · ${stat.sentenceCount}문장",
                fontSize = 12.sp,
                color = palette.mutedInk
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.surface)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Brush.horizontalGradient(PrismGradientColors))
                )
            }
        }
    }
}
