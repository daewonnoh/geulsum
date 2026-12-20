package com.myreader.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myreader.app.model.FootnoteMode
import com.myreader.app.model.PronunciationRule
import com.myreader.app.model.ReaderThemeMode
import com.myreader.app.model.SmartFilterConfig
import com.myreader.app.model.TableMathMode
import com.myreader.app.model.TtsSettings
import com.myreader.app.model.VoiceOption
import com.myreader.app.tts.CloudAndCustomTtsClient
import com.myreader.app.tts.EdgeNeuralTtsClient
import com.myreader.app.tts.PlaybackState
import com.myreader.app.tts.SupertonicModelState
import com.myreader.app.tts.SupertonicOnnxTtsClient
import com.myreader.app.ui.theme.LocalReaderPalette
import com.myreader.app.ui.theme.PrismGradientColors
import com.myreader.app.update.UpdateUiState
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    playbackState: PlaybackState,
    ttsSettings: TtsSettings,
    filterConfig: SmartFilterConfig,
    pronunciationRules: List<PronunciationRule>,
    themeMode: ReaderThemeMode,
    fontSizeSp: Float,
    currentVersionName: String,
    updateState: UpdateUiState,
    supertonicModelState: SupertonicModelState,
    supertonic2ModelState: SupertonicModelState,
    onDismiss: () -> Unit,
    onUpdateTts: ((TtsSettings) -> TtsSettings) -> Unit,
    onUpdateFilter: ((SmartFilterConfig) -> SmartFilterConfig) -> Unit,
    onPreviewVoice: (VoiceOption) -> Unit,
    onSetTheme: (ReaderThemeMode) -> Unit,
    onSetFontSize: (Float) -> Unit,
    onAddRule: (String, String) -> Unit,
    onDeleteRule: (PronunciationRule) -> Unit,
    onCheckUpdate: () -> Unit,
    onDownloadSupertonic: () -> Unit,
    onCancelSupertonicDownload: () -> Unit,
    onDeleteSupertonic: () -> Unit,
    onExportSupertonic: () -> Unit,
    onDownloadSupertonic2: () -> Unit,
    onCancelSupertonic2Download: () -> Unit,
    onDeleteSupertonic2: () -> Unit,
    onExportSupertonic2: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.background,
        contentColor = palette.ink,
        modifier = Modifier.statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
        ) {
            // 상단 헤더 + 닫기
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "글숨 설정",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.ink
                    )
                    Box(
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .width(36.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Brush.horizontalGradient(PrismGradientColors))
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.surface)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "닫기",
                        tint = palette.mutedInk,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // 1줄 세그먼트 필 탭
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.divider),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SegmentedTabPill(
                        title = "재생 · 화면",
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    SegmentedTabPill(
                        title = "음성 · 성우",
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.weight(1f)
                    )
                    SegmentedTabPill(
                        title = "필터 · 사전",
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp)
        ) {
            when (selectedTab) {
                0 -> PlaybackAndDisplayTab(
                    ttsSettings = ttsSettings,
                    themeMode = themeMode,
                    fontSizeSp = fontSizeSp,
                    onUpdateTts = onUpdateTts,
                    onSetTheme = onSetTheme,
                    onSetFontSize = onSetFontSize
                )
                1 -> VoiceAndEngineTab(
                    playbackState = playbackState,
                    ttsSettings = ttsSettings,
                    supertonicModelState = supertonicModelState,
                    supertonic2ModelState = supertonic2ModelState,
                    onUpdateTts = onUpdateTts,
                    onPreviewVoice = onPreviewVoice,
                    onDownloadSupertonic = onDownloadSupertonic,
                    onCancelSupertonicDownload = onCancelSupertonicDownload,
                    onDeleteSupertonic = onDeleteSupertonic,
                    onExportSupertonic = onExportSupertonic,
                    onDownloadSupertonic2 = onDownloadSupertonic2,
                    onCancelSupertonic2Download = onCancelSupertonic2Download,
                    onDeleteSupertonic2 = onDeleteSupertonic2,
                    onExportSupertonic2 = onExportSupertonic2
                )
                else -> SmartFilterTab(
                    filterConfig = filterConfig,
                    pronunciationRules = pronunciationRules,
                    onUpdateFilter = onUpdateFilter,
                    onAddRule = onAddRule,
                    onDeleteRule = onDeleteRule
                )
            }

            CreatorCreditCard(
                currentVersionName = currentVersionName,
                updateState = updateState,
                onCheckUpdate = onCheckUpdate
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SegmentedTabPill(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalReaderPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) palette.accent else Color.Transparent,
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 10.dp)
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) palette.onAccent else palette.mutedInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector? = null,
    badgeText: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalReaderPalette.current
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (icon != null) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.accent.copy(alpha = 0.14f))
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.ink
                    )
                }
                if (badgeText != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.accent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = badgeText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.accent,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun PlaybackAndDisplayTab(
    ttsSettings: TtsSettings,
    themeMode: ReaderThemeMode,
    fontSizeSp: Float,
    onUpdateTts: ((TtsSettings) -> TtsSettings) -> Unit,
    onSetTheme: (ReaderThemeMode) -> Unit,
    onSetFontSize: (Float) -> Unit
) {
    val palette = LocalReaderPalette.current
    val sliderColors = SliderDefaults.colors(
        thumbColor = palette.accent,
        activeTrackColor = palette.accent,
        inactiveTrackColor = palette.divider
    )

    // 1. 읽기 속도 · 음량 · 음높이 카드 (최상단)
    SettingsSectionCard(
        title = "읽기 속도 & 오디오",
        icon = Icons.Default.Speed,
        badgeText = String.format(Locale.US, "%.2fx", ttsSettings.speechRate)
    ) {
        Slider(
            value = ttsSettings.speechRate,
            onValueChange = { raw ->
                val stepped = (raw * 20f).roundToInt() / 20f
                onUpdateTts { it.copy(speechRate = stepped.coerceIn(0.5f, 3.0f)) }
            },
            valueRange = 0.5f..3.0f,
            colors = sliderColors
        )

        val presets = listOf(0.8f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.chunked(3).forEach { rowItems ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    rowItems.forEach { preset ->
                        val active = kotlin.math.abs(ttsSettings.speechRate - preset) < 0.03f
                        Surface(
                            onClick = { onUpdateTts { it.copy(speechRate = preset) } },
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) palette.accent else palette.surface,
                            border = BorderStroke(1.dp, if (active) palette.accent else palette.divider),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 7.dp)
                            ) {
                                Text(
                                    text = "${preset}x",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) palette.onAccent else palette.ink
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = palette.divider)
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("앱 내 음량", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = palette.ink)
            Text("${(ttsSettings.volume * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accent)
        }
        Slider(
            value = ttsSettings.volume,
            onValueChange = { v -> onUpdateTts { it.copy(volume = v.coerceIn(0f, 1f)) } },
            valueRange = 0f..1f,
            colors = sliderColors
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("음높이 (톤)", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = palette.ink)
            Text(String.format(Locale.US, "%.2f", ttsSettings.pitch), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accent)
        }
        Slider(
            value = ttsSettings.pitch,
            onValueChange = { p -> onUpdateTts { it.copy(pitch = p.coerceIn(0.6f, 1.5f)) } },
            valueRange = 0.6f..1.5f,
            colors = sliderColors
        )
    }

    // 2. 내부 디자인(컨셉 A · B · C) 비주얼 스와치 & 글자 크기 카드
    SettingsSectionCard(
        title = "리더 디자인 · 글자 크기",
        icon = Icons.Default.Palette,
        badgeText = "${fontSizeSp.toInt()}pt"
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            ReaderThemeMode.entries.forEach { mode ->
                val selected = themeMode == mode
                val (bgColor, accentColor, hlColor) = when (mode) {
                    ReaderThemeMode.LIGHT -> Triple(Color(0xFFF7F8FC), Color(0xFF3730A3), Color(0xFFFEF08A))
                    ReaderThemeMode.SEPIA -> Triple(Color(0xFFF6F1E7), Color(0xFF4338CA), Color(0xFFFDE68A))
                    ReaderThemeMode.DARK -> Triple(Color(0xFF000000), Color(0xFF818CF8), Color(0xFF22D3EE))
                }
                Surface(
                    onClick = { onSetTheme(mode) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) palette.accent.copy(alpha = 0.14f) else palette.surface,
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) palette.accent else palette.divider
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(bgColor)
                                    .border(1.dp, palette.divider, CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(accentColor)
                                    .border(1.dp, palette.surfaceElevated, CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(hlColor)
                                    .border(1.dp, palette.surfaceElevated, CircleShape)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = mode.labelKo,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) palette.accent else palette.ink
                        )
                        Text(
                            text = mode.designLabelKo.substringBefore(" ·"),
                            fontSize = 10.sp,
                            color = palette.mutedInk
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Slider(
            value = fontSizeSp,
            onValueChange = { onSetFontSize(it) },
            valueRange = 13f..26f,
            colors = sliderColors
        )
    }

    // 3. 각주 낭독 방식 카드
    SettingsSectionCard(
        title = "각주(Footnote) 낭독 방식",
        icon = Icons.Default.AutoAwesome
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            FootnoteMode.entries.forEach { mode ->
                val selected = ttsSettings.footnoteMode == mode
                Surface(
                    onClick = { onUpdateTts { it.copy(footnoteMode = mode) } },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) palette.accent else palette.surface,
                    border = BorderStroke(1.dp, if (selected) palette.accent else palette.divider),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = mode.shortLabelKo,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) palette.onAccent else palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        SwitchRow(
            title = "각주 시작·끝 안내 멘트",
            subtitle = "\"각주 1번 ... 각주 끝.\" 안내로 본문과 구분합니다",
            checked = ttsSettings.announceFootnoteCue,
            onCheckedChange = { c -> onUpdateTts { it.copy(announceFootnoteCue = c) } }
        )
        SwitchRow(
            title = "각주 전용 음색 구분",
            subtitle = "각주를 읽을 때 살짝 차분한 속도와 높은 톤으로 구분합니다",
            checked = ttsSettings.distinctFootnoteTone,
            onCheckedChange = { c -> onUpdateTts { it.copy(distinctFootnoteTone = c) } }
        )
    }
}

@Composable
private fun VoiceAndEngineTab(
    playbackState: PlaybackState,
    ttsSettings: TtsSettings,
    supertonicModelState: SupertonicModelState,
    supertonic2ModelState: SupertonicModelState,
    onUpdateTts: ((TtsSettings) -> TtsSettings) -> Unit,
    onPreviewVoice: (VoiceOption) -> Unit,
    onDownloadSupertonic: () -> Unit,
    onCancelSupertonicDownload: () -> Unit,
    onDeleteSupertonic: () -> Unit,
    onExportSupertonic: () -> Unit,
    onDownloadSupertonic2: () -> Unit,
    onCancelSupertonic2Download: () -> Unit,
    onDeleteSupertonic2: () -> Unit,
    onExportSupertonic2: () -> Unit
) {
    val palette = LocalReaderPalette.current
    var showEnginePickerDialog by remember { mutableStateOf(false) }
    var voicePickerLang by remember { mutableStateOf<String?>(null) }
    var setupDialogEngine by remember { mutableStateOf<String?>(null) }

    val activeEnginePkg = ttsSettings.enginePackage ?: playbackState.activeEnginePackage
    val activeEngineInfo = playbackState.availableEngines.firstOrNull { it.packageName == activeEnginePkg }
    val activeEngineLabel = activeEngineInfo?.label ?: "기기 기본 TTS"

    // 1. 음성 엔진 요약 카드 (+ 엔진 변경 팝업)
    SettingsSectionCard(
        title = "음성 엔진",
        icon = Icons.Default.GraphicEq
    ) {
        val isEdge = activeEnginePkg == EdgeNeuralTtsClient.ENGINE_PACKAGE
        val isSupertonic = activeEnginePkg == SupertonicOnnxTtsClient.ENGINE_PACKAGE
        val isCloud = CloudAndCustomTtsClient.isCloudOrCustomEngine(activeEnginePkg)
        val isOnline = isEdge || isCloud
        val qualityTag = when (activeEnginePkg) {
            EdgeNeuralTtsClient.ENGINE_PACKAGE -> "고음질 · 3성우"
            SupertonicOnnxTtsClient.ENGINE_PACKAGE -> "초고음질 · 10성우"
            CloudAndCustomTtsClient.ENGINE_AZURE_SPEECH -> "고음질 · 9성우"
            CloudAndCustomTtsClient.ENGINE_GOOGLE_CLOUD -> "고음질 · Neural2"
            CloudAndCustomTtsClient.ENGINE_CUSTOM_OPENAI -> "사용자 지정 AI"
            "com.google.android.tts" -> "표준 음질"
            else -> "기본 음질"
        }
        val statusBadge = when {
            isSupertonic && supertonicModelState.isDownloading -> "${(supertonicModelState.progress * 100).toInt()}%"
            isSupertonic && supertonicModelState.isInstalled -> "설치됨"
            isSupertonic -> "설치 필요"
            isCloud -> "연결됨"
            else -> null
        }

        EngineSelectorRow(
            label = activeEngineLabel,
            isRecommended = isEdge || isSupertonic,
            connectionTag = if (activeEnginePkg == CloudAndCustomTtsClient.ENGINE_CUSTOM_OPENAI) "로컬 서버" else if (isOnline) "인터넷 필요" else "오프라인",
            isOnline = isOnline,
            qualityTag = qualityTag,
            isHighQuality = isEdge || isSupertonic || isCloud,
            selected = true,
            badgeText = statusBadge,
            badgePositive = (isSupertonic && supertonicModelState.isInstalled) || isCloud,
            showSettingsIcon = isSupertonic || isCloud,
            onSelect = { showEnginePickerDialog = true },
            onOpenSettings = { setupDialogEngine = activeEnginePkg }
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { showEnginePickerDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("다른 음성 엔진으로 변경 ▸", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }

    // 2. 성우 선택 요약 카드 (한국어 1줄 + 영어 1줄 + 자동 전환 스위치 + 선택 팝업)
    val selectedKoVoice = playbackState.koreanVoices.firstOrNull { it.name == ttsSettings.koreanVoiceName }
        ?: playbackState.koreanVoices.firstOrNull()
    val selectedEnVoice = playbackState.englishVoices.firstOrNull { it.name == ttsSettings.englishVoiceName }
        ?: playbackState.englishVoices.firstOrNull()

    SettingsSectionCard(
        title = "성우 선택 (한국어 · 영어)",
        icon = Icons.Default.RecordVoiceOver
    ) {
        // 한국어 성우 1줄
        Surface(
            onClick = { voicePickerLang = "ko" },
            shape = RoundedCornerShape(14.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.divider),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "한국어 (${playbackState.koreanVoices.size}명)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.mutedInk
                    )
                    Text(
                        text = selectedKoVoice?.displayName ?: "기본 한국어 성우",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selectedKoVoice != null) {
                    IconButton(
                        onClick = { onPreviewVoice(selectedKoVoice) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "미리듣기",
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                TextButton(onClick = { voicePickerLang = "ko" }) {
                    Text("변경", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        SwitchRow(
            title = "영어 문장·초록 자동 성우 전환",
            subtitle = "영문 초록이나 영어 문장이 나오면 영어 성우로 자동 전환합니다",
            checked = ttsSettings.autoSwitchLanguage,
            onCheckedChange = { c -> onUpdateTts { it.copy(autoSwitchLanguage = c) } }
        )
        Spacer(Modifier.height(8.dp))

        // 영어 성우 1줄
        Surface(
            onClick = { voicePickerLang = "en" },
            shape = RoundedCornerShape(14.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.divider),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "영어 (${playbackState.englishVoices.size}명)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.mutedInk
                    )
                    Text(
                        text = selectedEnVoice?.displayName ?: "기본 영어 성우",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selectedEnVoice != null) {
                    IconButton(
                        onClick = { onPreviewVoice(selectedEnVoice) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "미리듣기",
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                TextButton(onClick = { voicePickerLang = "en" }) {
                    Text("변경", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                }
            }
        }
    }

    // 설치된 오프라인 모델(Supertonic 3 / 2) 용량 확인 및 바로 삭제 카드
    var deleteConfirmTarget by remember { mutableStateOf<String?>(null) }
    if (supertonicModelState.isInstalled || supertonic2ModelState.isInstalled) {
        val totalInstalledMb = (if (supertonicModelState.isInstalled) supertonicModelState.installedSizeMb else 0) +
            (if (supertonic2ModelState.isInstalled) supertonic2ModelState.installedSizeMb else 0)
        SettingsSectionCard(
            title = "오프라인 모델 관리",
            icon = Icons.Default.DeleteOutline,
            badgeText = "${totalInstalledMb}MB 사용 중"
        ) {
            if (supertonicModelState.isInstalled && supertonic2ModelState.isInstalled) {
                Text(
                    text = "Supertonic 3가 설치되어 있어 구버전 Supertonic 2를 삭제하면 저장 공간을 확보할 수 있습니다.",
                    fontSize = 11.5.sp,
                    color = palette.accent,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            if (supertonicModelState.isInstalled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Supertonic 3",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.ink
                        )
                        Text(
                            text = "약 ${supertonicModelState.installedSizeMb}MB · 오프라인 10성우",
                            fontSize = 11.sp,
                            color = palette.mutedInk
                        )
                    }
                    TextButton(onClick = { deleteConfirmTarget = SupertonicOnnxTtsClient.ENGINE_PACKAGE }) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Supertonic 3 삭제",
                            tint = Color(0xFFDC2626),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("삭제", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFDC2626))
                    }
                }
            }
            if (supertonicModelState.isInstalled && supertonic2ModelState.isInstalled) {
                Spacer(Modifier.height(8.dp))
            }
            if (supertonic2ModelState.isInstalled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Supertonic 2 (구버전)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.ink
                        )
                        Text(
                            text = "약 ${supertonic2ModelState.installedSizeMb}MB · 경량 오프라인 10성우",
                            fontSize = 11.sp,
                            color = palette.mutedInk
                        )
                    }
                    TextButton(onClick = { deleteConfirmTarget = SupertonicOnnxTtsClient.ENGINE_PACKAGE_V2 }) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Supertonic 2 삭제",
                            tint = Color(0xFFDC2626),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("삭제", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFDC2626))
                    }
                }
            }
        }
    }

    if (deleteConfirmTarget != null) {
        val target = deleteConfirmTarget!!
        val isV2 = target == SupertonicOnnxTtsClient.ENGINE_PACKAGE_V2
        val targetName = if (isV2) "Supertonic 2" else "Supertonic 3"
        val sizeMb = if (isV2) supertonic2ModelState.installedSizeMb else supertonicModelState.installedSizeMb
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            title = { Text("$targetName 모델 삭제", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "$targetName 오프라인 모델(약 ${sizeMb}MB)을 기기에서 삭제할까요? 필요하면 나중에 다시 내려받을 수 있습니다.",
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                    onClick = {
                        if (isV2) {
                            onDeleteSupertonic2()
                            if (activeEnginePkg == SupertonicOnnxTtsClient.ENGINE_PACKAGE_V2) {
                                val fallback = if (supertonicModelState.isInstalled) {
                                    SupertonicOnnxTtsClient.ENGINE_PACKAGE
                                } else {
                                    EdgeNeuralTtsClient.ENGINE_PACKAGE
                                }
                                onUpdateTts {
                                    it.copy(
                                        enginePackage = fallback,
                                        koreanVoiceName = null,
                                        englishVoiceName = null
                                    )
                                }
                            }
                        } else {
                            onDeleteSupertonic()
                            if (activeEnginePkg == SupertonicOnnxTtsClient.ENGINE_PACKAGE) {
                                val fallback = if (supertonic2ModelState.isInstalled) {
                                    SupertonicOnnxTtsClient.ENGINE_PACKAGE_V2
                                } else {
                                    EdgeNeuralTtsClient.ENGINE_PACKAGE
                                }
                                onUpdateTts {
                                    it.copy(
                                        enginePackage = fallback,
                                        koreanVoiceName = null,
                                        englishVoiceName = null
                                    )
                                }
                            }
                        }
                        deleteConfirmTarget = null
                    }
                ) { Text("삭제") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTarget = null }) { Text("취소") }
            }
        )
    }

    // 음성 엔진 전체 선택 다이얼로그 (시안 2 컬러 알약 태그형)
    if (showEnginePickerDialog) {
        var advancedExpanded by remember(activeEnginePkg) {
            mutableStateOf(CloudAndCustomTtsClient.isCloudOrCustomEngine(activeEnginePkg))
        }
        val basicEngines = playbackState.availableEngines.filter { eng ->
            eng.packageName != SupertonicOnnxTtsClient.ENGINE_PACKAGE &&
                eng.packageName != SupertonicOnnxTtsClient.ENGINE_PACKAGE_V2 &&
                !CloudAndCustomTtsClient.isCloudOrCustomEngine(eng.packageName)
        }
        val supertonicEngine = playbackState.availableEngines.firstOrNull {
            it.packageName == SupertonicOnnxTtsClient.ENGINE_PACKAGE
        }
        val supertonic2Engine = playbackState.availableEngines.firstOrNull {
            it.packageName == SupertonicOnnxTtsClient.ENGINE_PACKAGE_V2
        }
        val advancedEngines = playbackState.availableEngines.filter {
            CloudAndCustomTtsClient.isCloudOrCustomEngine(it.packageName)
        }

        AlertDialog(
            onDismissRequest = { showEnginePickerDialog = false },
            title = { Text("음성 엔진 선택", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text("기본 · 바로 듣기", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.mutedInk)
                    for (engine in basicEngines) {
                        val selected = activeEnginePkg == engine.packageName
                        val isEdge = engine.packageName == EdgeNeuralTtsClient.ENGINE_PACKAGE
                        val isGoogleSystem = engine.packageName == "com.google.android.tts"
                        EngineSelectorRow(
                            label = engine.label,
                            isRecommended = isEdge,
                            connectionTag = if (isEdge) "인터넷 필요" else "오프라인",
                            isOnline = isEdge,
                            qualityTag = when {
                                isEdge -> "고음질 · 3성우"
                                isGoogleSystem -> "표준 음질"
                                else -> "기본 음질"
                            },
                            isHighQuality = isEdge,
                            selected = selected,
                            badgeText = null,
                            badgePositive = false,
                            showSettingsIcon = false,
                            onSelect = {
                                onUpdateTts {
                                    it.copy(
                                        enginePackage = engine.packageName,
                                        koreanVoiceName = null,
                                        englishVoiceName = null
                                    )
                                }
                                showEnginePickerDialog = false
                            },
                            onOpenSettings = {}
                        )
                    }

                    if (supertonicEngine != null || supertonic2Engine != null) {
                        Spacer(Modifier.height(4.dp))
                        Text("오프라인 초고음질 · 1회 다운로드", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.mutedInk)
                    }
                    if (supertonicEngine != null) {
                        val selected = activeEnginePkg == supertonicEngine.packageName
                        val badge = when {
                            supertonicModelState.isDownloading -> "${(supertonicModelState.progress * 100).toInt()}%"
                            supertonicModelState.isInstalled -> "설치됨"
                            else -> "설치 필요"
                        }
                        EngineSelectorRow(
                            label = supertonicEngine.label,
                            isRecommended = true,
                            connectionTag = "오프라인",
                            isOnline = false,
                            qualityTag = "31개 언어 · 10성우",
                            isHighQuality = true,
                            selected = selected,
                            badgeText = badge,
                            badgePositive = supertonicModelState.isInstalled,
                            showSettingsIcon = true,
                            onSelect = {
                                if (supertonicModelState.isInstalled) {
                                    onUpdateTts {
                                        it.copy(
                                            enginePackage = supertonicEngine.packageName,
                                            koreanVoiceName = null,
                                            englishVoiceName = null
                                        )
                                    }
                                    showEnginePickerDialog = false
                                } else {
                                    showEnginePickerDialog = false
                                    setupDialogEngine = supertonicEngine.packageName
                                }
                            },
                            onOpenSettings = {
                                showEnginePickerDialog = false
                                setupDialogEngine = supertonicEngine.packageName
                            }
                        )
                    }
                    if (supertonic2Engine != null) {
                        val selected2 = activeEnginePkg == supertonic2Engine.packageName
                        val badge2 = when {
                            supertonic2ModelState.isDownloading -> "${(supertonic2ModelState.progress * 100).toInt()}%"
                            supertonic2ModelState.isInstalled -> "설치됨"
                            else -> "설치 필요"
                        }
                        EngineSelectorRow(
                            label = supertonic2Engine.label,
                            isRecommended = false,
                            connectionTag = "오프라인",
                            isOnline = false,
                            qualityTag = "경량 251MB · 10성우",
                            isHighQuality = true,
                            selected = selected2,
                            badgeText = badge2,
                            badgePositive = supertonic2ModelState.isInstalled,
                            showSettingsIcon = true,
                            onSelect = {
                                if (supertonic2ModelState.isInstalled) {
                                    onUpdateTts {
                                        it.copy(
                                            enginePackage = supertonic2Engine.packageName,
                                            koreanVoiceName = null,
                                            englishVoiceName = null
                                        )
                                    }
                                    showEnginePickerDialog = false
                                } else {
                                    showEnginePickerDialog = false
                                    setupDialogEngine = supertonic2Engine.packageName
                                }
                            },
                            onOpenSettings = {
                                showEnginePickerDialog = false
                                setupDialogEngine = supertonic2Engine.packageName
                            }
                        )
                    }

                    if (advancedEngines.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Surface(
                            onClick = { advancedExpanded = !advancedExpanded },
                            shape = RoundedCornerShape(12.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "고급 · API 키 / 로컬 서버 연동 (${advancedEngines.size})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.mutedInk
                                )
                                Icon(
                                    imageVector = if (advancedExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    tint = palette.mutedInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (advancedExpanded) {
                            for (engine in advancedEngines) {
                                val selected = activeEnginePkg == engine.packageName
                                val isConfigured = when (engine.packageName) {
                                    CloudAndCustomTtsClient.ENGINE_GOOGLE_CLOUD -> ttsSettings.googleCloudApiKey.isNotBlank()
                                    CloudAndCustomTtsClient.ENGINE_AZURE_SPEECH -> ttsSettings.azureSpeechKey.isNotBlank()
                                    CloudAndCustomTtsClient.ENGINE_CUSTOM_OPENAI -> ttsSettings.customTtsBaseUrl.isNotBlank()
                                    else -> false
                                }
                                val qualityTag = when (engine.packageName) {
                                    CloudAndCustomTtsClient.ENGINE_AZURE_SPEECH -> "고음질 · 9성우"
                                    CloudAndCustomTtsClient.ENGINE_GOOGLE_CLOUD -> "고음질 · Neural2"
                                    CloudAndCustomTtsClient.ENGINE_CUSTOM_OPENAI -> "사용자 지정 AI"
                                    else -> "고음질"
                                }
                                EngineSelectorRow(
                                    label = engine.label,
                                    isRecommended = false,
                                    connectionTag = if (engine.packageName == CloudAndCustomTtsClient.ENGINE_CUSTOM_OPENAI) "로컬 서버" else "인터넷 필요",
                                    isOnline = true,
                                    qualityTag = qualityTag,
                                    isHighQuality = true,
                                    selected = selected,
                                    badgeText = if (isConfigured) "연결됨" else "키 설정",
                                    badgePositive = isConfigured,
                                    showSettingsIcon = true,
                                    onSelect = {
                                        if (isConfigured) {
                                            onUpdateTts {
                                                it.copy(
                                                    enginePackage = engine.packageName,
                                                    koreanVoiceName = null,
                                                    englishVoiceName = null
                                                )
                                            }
                                            showEnginePickerDialog = false
                                        } else {
                                            showEnginePickerDialog = false
                                            setupDialogEngine = engine.packageName
                                        }
                                    },
                                    onOpenSettings = {
                                        showEnginePickerDialog = false
                                        setupDialogEngine = engine.packageName
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showEnginePickerDialog = false }) { Text("닫기") }
            }
        )
    }

    // 성우 선택 다이얼로그 (한국어 / 영어)
    if (voicePickerLang != null) {
        val isKo = voicePickerLang == "ko"
        val voices = if (isKo) playbackState.koreanVoices else playbackState.englishVoices
        val currentSelected = if (isKo) ttsSettings.koreanVoiceName else ttsSettings.englishVoiceName
        AlertDialog(
            onDismissRequest = { voicePickerLang = null },
            title = {
                Text(
                    text = if (isKo) "한국어 성우 선택 (${voices.size}명)" else "영어 성우 선택 (${voices.size}명)",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    VoiceListSection(
                        voices = voices,
                        selectedVoiceName = currentSelected,
                        emptyText = if (isKo) {
                            "선택 가능한 한국어 성우가 없습니다."
                        } else {
                            "선택 가능한 영어 성우가 없습니다."
                        },
                        onSelect = { name ->
                            if (isKo) {
                                onUpdateTts { it.copy(koreanVoiceName = name) }
                            } else {
                                onUpdateTts { it.copy(englishVoiceName = name) }
                            }
                            voicePickerLang = null
                        },
                        onPreview = onPreviewVoice
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { voicePickerLang = null }) { Text("닫기") }
            }
        )
    }

    // 전용 다운로드 / API 키 설정 다이얼로그
    when (setupDialogEngine) {
        SupertonicOnnxTtsClient.ENGINE_PACKAGE_V2 -> {
            AlertDialog(
                onDismissRequest = { setupDialogEngine = null },
                title = { Text("Supertone Supertonic 2 경량 오프라인 모델", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Wi-Fi로 1회(약 251MB)만 내려받으면 인터넷 없이 가볍고 빠르게 한국어·영어 10성우를 무제한 사용할 수 있습니다.",
                            fontSize = 12.sp
                        )
                        Text(text = supertonic2ModelState.statusText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        if (supertonic2ModelState.errorMessage != null) {
                            Text(text = supertonic2ModelState.errorMessage, fontSize = 11.sp, color = Color(0xFFDC2626))
                        }
                        if (supertonic2ModelState.isDownloading) {
                            LinearProgressIndicator(progress = { supertonic2ModelState.progress }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                },
                confirmButton = {
                    when {
                        supertonic2ModelState.isDownloading -> TextButton(onClick = onCancelSupertonic2Download) { Text("다운로드 취소") }
                        supertonic2ModelState.isInstalled -> Button(
                            onClick = {
                                onUpdateTts {
                                    it.copy(
                                        enginePackage = SupertonicOnnxTtsClient.ENGINE_PACKAGE_V2,
                                        koreanVoiceName = null,
                                        englishVoiceName = null
                                    )
                                }
                                setupDialogEngine = null
                            }
                        ) { Text("이 엔진 사용하기") }
                        else -> Button(onClick = onDownloadSupertonic2) { Text("다운로드 시작") }
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (supertonic2ModelState.isInstalled && !supertonic2ModelState.isDownloading) {
                            TextButton(onClick = onExportSupertonic2) { Text("Download로 내보내기") }
                            TextButton(onClick = onDeleteSupertonic2) { Text("모델 삭제", color = Color(0xFFDC2626)) }
                        }
                        TextButton(onClick = { setupDialogEngine = null }) { Text("닫기") }
                    }
                }
            )
        }
        SupertonicOnnxTtsClient.ENGINE_PACKAGE -> {
            AlertDialog(
                onDismissRequest = { setupDialogEngine = null },
                title = { Text("Supertone Supertonic 3 오프라인 모델", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Wi-Fi로 1회(약 380MB)만 내려받으면 인터넷 없이 44.1kHz 고음질 31개 언어·10성우를 무제한 사용할 수 있습니다.",
                            fontSize = 12.sp
                        )
                        Text(
                            text = supertonicModelState.statusText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (supertonicModelState.errorMessage != null) {
                            Text(
                                text = supertonicModelState.errorMessage,
                                fontSize = 11.sp,
                                color = Color(0xFFDC2626)
                            )
                        }
                        if (supertonicModelState.isDownloading) {
                            LinearProgressIndicator(
                                progress = { supertonicModelState.progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                },
                confirmButton = {
                    when {
                        supertonicModelState.isDownloading -> {
                            TextButton(onClick = onCancelSupertonicDownload) { Text("다운로드 취소") }
                        }
                        supertonicModelState.isInstalled -> {
                            Button(
                                onClick = {
                                    onUpdateTts {
                                        it.copy(
                                            enginePackage = SupertonicOnnxTtsClient.ENGINE_PACKAGE,
                                            koreanVoiceName = null,
                                            englishVoiceName = null
                                        )
                                    }
                                    setupDialogEngine = null
                                }
                            ) { Text("이 엔진 사용하기") }
                        }
                        else -> {
                            Button(onClick = onDownloadSupertonic) { Text("다운로드 시작") }
                        }
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (supertonicModelState.isInstalled && !supertonicModelState.isDownloading) {
                            TextButton(onClick = onExportSupertonic) { Text("Download로 내보내기") }
                            TextButton(onClick = onDeleteSupertonic) { Text("모델 삭제", color = Color(0xFFDC2626)) }
                        }
                        TextButton(onClick = { setupDialogEngine = null }) { Text("닫기") }
                    }
                }
            )
        }
        CloudAndCustomTtsClient.ENGINE_AZURE_SPEECH -> {
            var draftKey by remember { mutableStateOf(ttsSettings.azureSpeechKey) }
            var draftRegion by remember { mutableStateOf(ttsSettings.azureSpeechRegion.ifBlank { "koreacentral" }) }
            AlertDialog(
                onDismissRequest = { setupDialogEngine = null },
                title = { Text("Azure AI Speech 연결", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Azure Speech F0 무료 티어(월 50만 자) 키를 입력하면 지민·봉진·국민·서현·순복·유진 등 한국어 9성우를 모두 사용할 수 있습니다. 키는 기기 내에만 안전하게 저장됩니다.",
                            fontSize = 12.sp
                        )
                        OutlinedTextField(
                            value = draftKey,
                            onValueChange = { draftKey = it.trim() },
                            label = { Text("Azure Subscription Key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = draftRegion,
                            onValueChange = { draftRegion = it.trim() },
                            label = { Text("Region (예: koreacentral, eastus)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = draftKey.isNotBlank(),
                        onClick = {
                            onUpdateTts {
                                it.copy(
                                    azureSpeechKey = draftKey,
                                    azureSpeechRegion = draftRegion.ifBlank { "koreacentral" },
                                    enginePackage = CloudAndCustomTtsClient.ENGINE_AZURE_SPEECH,
                                    koreanVoiceName = null,
                                    englishVoiceName = null
                                )
                            }
                            setupDialogEngine = null
                        }
                    ) { Text("저장 및 사용") }
                },
                dismissButton = {
                    TextButton(onClick = { setupDialogEngine = null }) { Text("취소") }
                }
            )
        }
        CloudAndCustomTtsClient.ENGINE_GOOGLE_CLOUD -> {
            var draftKey by remember { mutableStateOf(ttsSettings.googleCloudApiKey) }
            AlertDialog(
                onDismissRequest = { setupDialogEngine = null },
                title = { Text("Google Cloud TTS 연결", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Google Cloud Console에서 Text-to-Speech API 키를 입력하면 매월 Neural2 100만 자 · WaveNet 400만 자를 무료로 사용할 수 있습니다. 키는 기기 내에만 저장됩니다.",
                            fontSize = 12.sp
                        )
                        OutlinedTextField(
                            value = draftKey,
                            onValueChange = { draftKey = it.trim() },
                            label = { Text("Google Cloud API Key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = draftKey.isNotBlank(),
                        onClick = {
                            onUpdateTts {
                                it.copy(
                                    googleCloudApiKey = draftKey,
                                    enginePackage = CloudAndCustomTtsClient.ENGINE_GOOGLE_CLOUD,
                                    koreanVoiceName = null,
                                    englishVoiceName = null
                                )
                            }
                            setupDialogEngine = null
                        }
                    ) { Text("저장 및 사용") }
                },
                dismissButton = {
                    TextButton(onClick = { setupDialogEngine = null }) { Text("취소") }
                }
            )
        }
        CloudAndCustomTtsClient.ENGINE_CUSTOM_OPENAI -> {
            var draftUrl by remember { mutableStateOf(ttsSettings.customTtsBaseUrl) }
            var draftModel by remember { mutableStateOf(ttsSettings.customTtsModel.ifBlank { "tts-1" }) }
            var draftVoice by remember { mutableStateOf(ttsSettings.customTtsVoice.ifBlank { "alloy" }) }
            var draftKey by remember { mutableStateOf(ttsSettings.customTtsApiKey) }
            AlertDialog(
                onDismissRequest = { setupDialogEngine = null },
                title = { Text("커스텀 로컬 TTS 서버 연결", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "CosyVoice 3.0 · Qwen3-TTS · Fish Speech · Kokoro-FastAPI 등 OpenAI `/v1/audio/speech` 호환 서버 주소를 입력하세요.",
                            fontSize = 12.sp
                        )
                        OutlinedTextField(
                            value = draftUrl,
                            onValueChange = { draftUrl = it.trim() },
                            label = { Text("서버 URL (예: http://192.168.0.10:8880)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = draftModel,
                                onValueChange = { draftModel = it.trim() },
                                label = { Text("Model") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = draftVoice,
                                onValueChange = { draftVoice = it.trim() },
                                label = { Text("Voice ID") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = draftKey,
                            onValueChange = { draftKey = it.trim() },
                            label = { Text("API Key (선택)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = draftUrl.isNotBlank(),
                        onClick = {
                            onUpdateTts {
                                it.copy(
                                    customTtsBaseUrl = draftUrl,
                                    customTtsModel = draftModel.ifBlank { "tts-1" },
                                    customTtsVoice = draftVoice.ifBlank { "alloy" },
                                    customTtsApiKey = draftKey,
                                    enginePackage = CloudAndCustomTtsClient.ENGINE_CUSTOM_OPENAI,
                                    koreanVoiceName = null,
                                    englishVoiceName = null
                                )
                            }
                            setupDialogEngine = null
                        }
                    ) { Text("저장 및 사용") }
                },
                dismissButton = {
                    TextButton(onClick = { setupDialogEngine = null }) { Text("취소") }
                }
            )
        }
    }
}

@Composable
private fun VoiceListSection(
    voices: List<VoiceOption>,
    selectedVoiceName: String?,
    emptyText: String,
    onSelect: (String) -> Unit,
    onPreview: (VoiceOption) -> Unit
) {
    val palette = LocalReaderPalette.current
    if (voices.isEmpty()) {
        Text(emptyText, fontSize = 12.sp, color = palette.mutedInk)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        voices.take(10).forEach { option ->
            val isSelected = selectedVoiceName == option.name
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isSelected) palette.accent.copy(alpha = 0.14f) else palette.surface,
                border = BorderStroke(1.dp, if (isSelected) palette.accent else palette.divider),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(option.name) }
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = option.displayName,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = palette.ink,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        onClick = { onPreview(option) },
                        shape = CircleShape,
                        color = palette.accent.copy(alpha = 0.14f),
                        modifier = Modifier.size(30.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "미리듣기",
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartFilterTab(
    filterConfig: SmartFilterConfig,
    pronunciationRules: List<PronunciationRule>,
    onUpdateFilter: ((SmartFilterConfig) -> SmartFilterConfig) -> Unit,
    onAddRule: (String, String) -> Unit,
    onDeleteRule: (PronunciationRule) -> Unit
) {
    val palette = LocalReaderPalette.current
    var patternText by remember { mutableStateOf("") }
    var replacementText by remember { mutableStateOf("") }

    SettingsSectionCard(
        title = "표 · 수식 스마트 스킵",
        icon = Icons.Default.AutoAwesome
    ) {
        Text(
            text = filterConfig.tableMathMode.descKo,
            fontSize = 12.sp,
            color = palette.mutedInk,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            TableMathMode.entries.forEach { mode ->
                val selected = filterConfig.tableMathMode == mode
                Surface(
                    onClick = { onUpdateFilter { it.copy(tableMathMode = mode) } },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) palette.accent else palette.surface,
                    border = BorderStroke(1.dp, if (selected) palette.accent else palette.divider),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = mode.labelKo,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) palette.onAccent else palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    SettingsSectionCard(
        title = "한·영 논문 원클릭 스마트 필터",
        icon = Icons.Default.Translate
    ) {
        SwitchRow(
            title = "한자 · 영어 병기 자동 생략",
            subtitle = "자유주의(自由主義), 이론(Dual Coding Theory) → 한글만 자연스럽게 읽습니다",
            checked = filterConfig.stripHanjaInParentheses,
            onCheckedChange = { c -> onUpdateFilter { it.copy(stripHanjaInParentheses = c) } }
        )
        HorizontalDivider(color = palette.divider)
        SwitchRow(
            title = "본문 내주 인용 건너뛰기",
            subtitle = "(김민수, 2024: 12), [1, 2], (Smith et al., 2021) 생략",
            checked = filterConfig.skipInlineCitations,
            onCheckedChange = { c -> onUpdateFilter { it.copy(skipInlineCitations = c) } }
        )
        HorizontalDivider(color = palette.divider)
        SwitchRow(
            title = "학술 약어 · URL 자연 발음",
            subtitle = "p. 12 → 12쪽, et al. → 등, cf. → 참고, URL → 웹 링크",
            checked = filterConfig.normalizeAcademicAbbr,
            onCheckedChange = { c -> onUpdateFilter { it.copy(normalizeAcademicAbbr = c) } }
        )
        HorizontalDivider(color = palette.divider)
        SwitchRow(
            title = "참고문헌(References) 시작 시 자동 정지",
            subtitle = "논문 본문이 끝나고 참고문헌이 나오면 자동으로 멈춥니다",
            checked = filterConfig.stopAtReferences,
            onCheckedChange = { c -> onUpdateFilter { it.copy(stopAtReferences = c) } }
        )
    }

    SettingsSectionCard(
        title = "사용자 발음 교정 사전",
        icon = Icons.Default.RecordVoiceOver
    ) {
        Text(
            text = "전공 용어, 외래어 인명, 약어가 어색하게 읽힐 때 원하는 발음을 등록하세요.",
            fontSize = 12.sp,
            color = palette.mutedInk
        )
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = patternText,
                onValueChange = { patternText = it },
                label = { Text("원문 (예: Foucault)", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = replacementText,
                onValueChange = { replacementText = it },
                label = { Text("읽을 발음 (예: 푸코)", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                if (patternText.isNotBlank()) {
                    onAddRule(patternText, replacementText)
                    patternText = ""
                    replacementText = ""
                }
            },
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("발음 규칙 추가")
        }

        Spacer(Modifier.height(10.dp))
        if (pronunciationRules.isEmpty()) {
            Text("등록된 사용자 발음 규칙이 없습니다.", fontSize = 12.sp, color = palette.mutedInk)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                pronunciationRules.forEach { rule ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.divider),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${rule.pattern}  →  ${rule.replacement.ifBlank { "(생략)" }}",
                                fontSize = 13.sp,
                                color = palette.ink,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onDeleteRule(rule) }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "삭제",
                                    tint = palette.mutedInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalReaderPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.ink)
            Text(text = subtitle, fontSize = 11.sp, color = palette.mutedInk)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.mutedInk,
                uncheckedTrackColor = palette.surface
            )
        )
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EngineSelectorRow(
    label: String,
    isRecommended: Boolean,
    connectionTag: String,
    isOnline: Boolean,
    qualityTag: String,
    isHighQuality: Boolean,
    selected: Boolean,
    badgeText: String?,
    badgePositive: Boolean,
    showSettingsIcon: Boolean,
    onSelect: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalReaderPalette.current
    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) palette.accent.copy(alpha = 0.14f) else palette.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) palette.accent else palette.divider
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = palette.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isRecommended) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = palette.accent
                        ) {
                            Text(
                                text = "추천",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.onAccent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (badgeText != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (badgePositive) Color(0xFF16A34A).copy(alpha = 0.16f) else palette.accent.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = badgeText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (badgePositive) Color(0xFF15803D) else palette.accent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // 연결 방식 태그 (오프라인 / 인터넷 필요)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isOnline) Color(0xFF2563EB).copy(alpha = 0.13f) else Color(0xFF16A34A).copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = connectionTag,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isOnline) Color(0xFF1D4ED8) else Color(0xFF15803D),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    // 음질 등급 태그
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isHighQuality) palette.accent.copy(alpha = 0.14f) else Color.Transparent,
                        border = if (isHighQuality) null else BorderStroke(1.dp, palette.divider)
                    ) {
                        Text(
                            text = qualityTag,
                            fontSize = 10.sp,
                            fontWeight = if (isHighQuality) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isHighQuality) palette.accent else palette.mutedInk,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (showSettingsIcon) {
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "엔진 설정",
                        tint = palette.mutedInk,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (selected) palette.accent else Color.Transparent)
                    .border(
                        width = 1.5.dp,
                        color = if (selected) palette.accent else palette.mutedInk.copy(alpha = 0.5f),
                        shape = CircleShape
                    )
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = palette.onAccent,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}
