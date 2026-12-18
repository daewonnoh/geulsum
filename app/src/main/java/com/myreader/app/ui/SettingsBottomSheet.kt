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
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Translate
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
    onDeleteSupertonic: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.background,
        contentColor = palette.ink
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
                        text = "리더 설정",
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
                        title = "오디오 · 디자인",
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    SegmentedTabPill(
                        title = "필터 · 발음사전",
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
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
            if (selectedTab == 0) {
                VoiceAndAudioTab(
                    playbackState = playbackState,
                    ttsSettings = ttsSettings,
                    supertonicModelState = supertonicModelState,
                    themeMode = themeMode,
                    fontSizeSp = fontSizeSp,
                    onUpdateTts = onUpdateTts,
                    onPreviewVoice = onPreviewVoice,
                    onSetTheme = onSetTheme,
                    onSetFontSize = onSetFontSize,
                    onDownloadSupertonic = onDownloadSupertonic,
                    onCancelSupertonicDownload = onCancelSupertonicDownload,
                    onDeleteSupertonic = onDeleteSupertonic
                )
            } else {
                SmartFilterTab(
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
private fun VoiceAndAudioTab(
    playbackState: PlaybackState,
    ttsSettings: TtsSettings,
    supertonicModelState: SupertonicModelState,
    themeMode: ReaderThemeMode,
    fontSizeSp: Float,
    onUpdateTts: ((TtsSettings) -> TtsSettings) -> Unit,
    onPreviewVoice: (VoiceOption) -> Unit,
    onSetTheme: (ReaderThemeMode) -> Unit,
    onSetFontSize: (Float) -> Unit,
    onDownloadSupertonic: () -> Unit,
    onCancelSupertonicDownload: () -> Unit,
    onDeleteSupertonic: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val sliderColors = SliderDefaults.colors(
        thumbColor = palette.accent,
        activeTrackColor = palette.accent,
        inactiveTrackColor = palette.divider
    )

    // 1. TTS 엔진 카드
    SettingsSectionCard(
        title = "음성 엔진",
        icon = Icons.Default.GraphicEq
    ) {
        if (playbackState.availableEngines.isEmpty()) {
            Text("설치된 TTS 엔진 정보를 불러오는 중입니다.", fontSize = 12.sp, color = palette.mutedInk)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (engine in playbackState.availableEngines) {
                    val selected = (ttsSettings.enginePackage ?: playbackState.activeEnginePackage) == engine.packageName
                    val subtitle = when (engine.packageName) {
                        EdgeNeuralTtsClient.ENGINE_PACKAGE -> "무가입 무료 신경망 음성 · 한국어 3명 · 인터넷 필요"
                        SupertonicOnnxTtsClient.ENGINE_PACKAGE -> "100% 오프라인 ONNX · 44.1kHz · 10성우 (251MB 모델 1회 다운로드)"
                        CloudAndCustomTtsClient.ENGINE_GOOGLE_CLOUD -> "API 키 입력 · 월 100만~400만 자 무료 · Neural2/WaveNet"
                        CloudAndCustomTtsClient.ENGINE_AZURE_SPEECH -> "API 키 입력 · 월 50만 자 F0 무료 · 한국어 9성우"
                        CloudAndCustomTtsClient.ENGINE_CUSTOM_OPENAI -> "연구실 PC/맥북 로컬 서버 연동 · OpenAI 호환 API"
                        else -> "기기 내장 무료 음성 · 오프라인 가능"
                    }
                    Surface(
                        onClick = {
                            onUpdateTts {
                                it.copy(
                                    enginePackage = engine.packageName,
                                    koreanVoiceName = null,
                                    englishVoiceName = null
                                )
                            }
                        },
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = engine.label,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = palette.ink
                                )
                                Text(
                                    text = subtitle,
                                    fontSize = 11.sp,
                                    color = palette.mutedInk
                                )
                            }
                            Spacer(Modifier.width(8.dp))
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
            }

            // 선택된 엔진별 추가 설정(BYOK 키 / 커스텀 URL / Supertonic 오프라인 모델 관리)
            val activePkg = ttsSettings.enginePackage ?: playbackState.activeEnginePackage
            when (activePkg) {
                SupertonicOnnxTtsClient.ENGINE_PACKAGE -> {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = palette.divider)
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Supertone Supertonic 2 오프라인 모델",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.ink
                        )
                        Text(
                            text = supertonicModelState.statusText,
                            fontSize = 12.sp,
                            color = palette.mutedInk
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
                                modifier = Modifier.fillMaxWidth(),
                                color = palette.accent,
                                trackColor = palette.divider
                            )
                            OutlinedButton(
                                onClick = onCancelSupertonicDownload,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("다운로드 취소")
                            }
                        } else if (supertonicModelState.isInstalled) {
                            OutlinedButton(
                                onClick = onDeleteSupertonic,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("오프라인 모델 삭제 (용량 회수)")
                            }
                        } else {
                            Button(
                                onClick = onDownloadSupertonic,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = palette.onAccent
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("오프라인 모델 다운로드 (약 251MB · Wi-Fi 권장)")
                            }
                        }
                    }
                }
                CloudAndCustomTtsClient.ENGINE_GOOGLE_CLOUD -> {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = palette.divider)
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Google Cloud TTS 설정 (기기 내 로컬 보관)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.ink
                        )
                        OutlinedTextField(
                            value = ttsSettings.googleCloudApiKey,
                            onValueChange = { key -> onUpdateTts { it.copy(googleCloudApiKey = key.trim()) } },
                            label = { Text("Google Cloud API Key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Google Cloud Console에서 Text-to-Speech API 활성화 후 키를 발급받으면 매월 Neural2 100만 자 · WaveNet 400만 자 무료입니다.",
                            fontSize = 11.sp,
                            color = palette.mutedInk
                        )
                    }
                }
                CloudAndCustomTtsClient.ENGINE_AZURE_SPEECH -> {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = palette.divider)
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Azure AI Speech 설정 (기기 내 로컬 보관)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.ink
                        )
                        OutlinedTextField(
                            value = ttsSettings.azureSpeechKey,
                            onValueChange = { key -> onUpdateTts { it.copy(azureSpeechKey = key.trim()) } },
                            label = { Text("Azure Speech Subscription Key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = ttsSettings.azureSpeechRegion,
                            onValueChange = { reg -> onUpdateTts { it.copy(azureSpeechRegion = reg.trim()) } },
                            label = { Text("Region (예: koreacentral, eastus)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Azure Speech F0 무료 티어는 매월 50만 자 무료이며, 지민·봉진·국민·서현·순복·유진 등 한국어 9성우를 모두 지원합니다.",
                            fontSize = 11.sp,
                            color = palette.mutedInk
                        )
                    }
                }
                CloudAndCustomTtsClient.ENGINE_CUSTOM_OPENAI -> {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = palette.divider)
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "커스텀 OpenAI 호환 로컬 TTS 서버",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.ink
                        )
                        OutlinedTextField(
                            value = ttsSettings.customTtsBaseUrl,
                            onValueChange = { u -> onUpdateTts { it.copy(customTtsBaseUrl = u.trim()) } },
                            label = { Text("서버 URL (예: http://192.168.0.10:8880)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = ttsSettings.customTtsModel,
                                onValueChange = { m -> onUpdateTts { it.copy(customTtsModel = m.trim()) } },
                                label = { Text("Model") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = ttsSettings.customTtsVoice,
                                onValueChange = { v -> onUpdateTts { it.copy(customTtsVoice = v.trim()) } },
                                label = { Text("Voice ID") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = ttsSettings.customTtsApiKey,
                            onValueChange = { k -> onUpdateTts { it.copy(customTtsApiKey = k.trim()) } },
                            label = { Text("API Key (선택)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "CosyVoice 3.0 · Qwen3-TTS · Fish Speech · Kokoro-FastAPI 등 `/v1/audio/speech` 호환 서버와 바로 연결됩니다.",
                            fontSize = 11.sp,
                            color = palette.mutedInk
                        )
                    }
                }
            }
        }
    }

    // 2. 읽기 속도 · 음량 · 음높이 카드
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

        // 균등 2행 3열 속도 프리셋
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

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = palette.divider)
        Spacer(Modifier.height(12.dp))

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

    // 4. 성우 선택 카드
    SettingsSectionCard(
        title = "성우 선택 (한국어 · 영어)",
        icon = Icons.Default.RecordVoiceOver
    ) {
        Text(
            text = "한국어 (${playbackState.koreanVoices.size}개 감지)",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = palette.mutedInk,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        VoiceListSection(
            voices = playbackState.koreanVoices,
            selectedVoiceName = ttsSettings.koreanVoiceName,
            emptyText = "기기 TTS 설정에서 한국어 음성 데이터를 설치하면 여러 성우를 선택할 수 있습니다.",
            onSelect = { name -> onUpdateTts { it.copy(koreanVoiceName = name) } },
            onPreview = onPreviewVoice
        )

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = palette.divider)
        Spacer(Modifier.height(8.dp))

        SwitchRow(
            title = "영어 문장·초록 자동 성우 전환",
            subtitle = "영문 초록이나 영어 문장이 나오면 영어 성우로 자동 전환합니다",
            checked = ttsSettings.autoSwitchLanguage,
            onCheckedChange = { c -> onUpdateTts { it.copy(autoSwitchLanguage = c) } }
        )

        Spacer(Modifier.height(6.dp))
        Text(
            text = "영어 (${playbackState.englishVoices.size}개 감지)",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = palette.mutedInk,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        VoiceListSection(
            voices = playbackState.englishVoices.take(8),
            selectedVoiceName = ttsSettings.englishVoiceName,
            emptyText = "설치된 영어 성우가 없으면 시스템 기본 영어 음성을 사용합니다.",
            onSelect = { name -> onUpdateTts { it.copy(englishVoiceName = name) } },
            onPreview = onPreviewVoice
        )
    }

    // 5. 내부 디자인(컨셉 A · B · C) 비주얼 스와치 & 글자 크기 카드
    SettingsSectionCard(
        title = "내부 디자인 · 글자 크기",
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
                    ReaderThemeMode.DARK -> Triple(Color(0xFF0D1025), Color(0xFF818CF8), Color(0xFF22D3EE))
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
