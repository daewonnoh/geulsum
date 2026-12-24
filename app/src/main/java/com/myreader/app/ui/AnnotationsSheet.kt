package com.myreader.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myreader.app.audio.VoiceMemoState
import com.myreader.app.data.NoteExportFormat
import com.myreader.app.model.AnnotationItem
import com.myreader.app.ui.theme.LocalReaderPalette
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotationsBottomSheet(
    annotations: List<AnnotationItem>,
    voiceMemoState: VoiceMemoState,
    onDismiss: () -> Unit,
    onJumpToSentence: (Int, Int) -> Unit,
    onTogglePlayVoiceMemo: (AnnotationItem) -> Unit,
    onDeleteAnnotation: (AnnotationItem) -> Unit,
    onSaveExport: (NoteExportFormat) -> Unit,
    onShareExport: (NoteExportFormat) -> Unit
) {
    val palette = LocalReaderPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedFormat by remember { mutableStateOf(NoteExportFormat.MARKDOWN) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surfaceElevated,
        contentColor = palette.ink
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Column {
                Text(
                    text = "하이라이트 · 메모 모아보기",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.ink
                )
                Text(
                    text = "총 ${annotations.size}건 · 탭하면 해당 문장으로 이동합니다",
                    fontSize = 12.sp,
                    color = palette.mutedInk
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = selectedFormat == NoteExportFormat.MARKDOWN,
                    onClick = { selectedFormat = NoteExportFormat.MARKDOWN },
                    label = { Text("MD (기본)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                )
                FilterChip(
                    selected = selectedFormat == NoteExportFormat.TXT,
                    onClick = { selectedFormat = NoteExportFormat.TXT },
                    label = { Text("TXT", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                )
                Spacer(Modifier.weight(1f))
                OutlinedButton(
                    enabled = annotations.isNotEmpty(),
                    onClick = { onSaveExport(selectedFormat) }
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("저장", fontSize = 12.sp)
                }
                Button(
                    enabled = annotations.isNotEmpty(),
                    onClick = { onShareExport(selectedFormat) },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent)
                ) {
                    Icon(Icons.Default.IosShare, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("공유", fontSize = 12.sp)
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = palette.divider)

            if (annotations.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "아직 저장된 하이라이트나 메모가 없습니다.\n문장을 길게 누르거나 하단 마이크/형광펜 버튼을 눌러보세요.",
                        fontSize = 13.sp,
                        color = palette.mutedInk
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                ) {
                    items(annotations, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onJumpToSentence(item.paragraphIndex, item.sentenceIndex)
                                    onDismiss()
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(Color(item.color.hex))
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "${item.color.labelKo} · 문단 ${item.paragraphIndex + 1}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.mutedInk,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onDeleteAnnotation(item) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "삭제",
                                            tint = palette.mutedInk,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = item.quoteText,
                                    fontSize = 13.sp,
                                    color = palette.ink,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )

                                if (!item.noteText.isNullOrBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "메모: ${item.noteText}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.accent
                                    )
                                }

                                if (!item.voiceMemoPath.isNullOrBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    val isPlayingThis = voiceMemoState.playingAnnotationId == item.id
                                    val sec = String.format(Locale.US, "%.1f", item.voiceDurationMs / 1000.0)
                                    Surface(
                                        onClick = { onTogglePlayVoiceMemo(item) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = palette.accent.copy(alpha = 0.14f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (isPlayingThis) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                tint = palette.accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                imageVector = Icons.Default.Mic,
                                                contentDescription = null,
                                                tint = palette.accent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = if (isPlayingThis) "음성 메모 재생 중..." else "음성 메모 듣기 (${sec}초)",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.accent
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
