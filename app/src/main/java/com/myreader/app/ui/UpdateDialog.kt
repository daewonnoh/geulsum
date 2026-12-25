package com.myreader.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myreader.app.ui.theme.LocalReaderPalette
import com.myreader.app.update.AppUpdateInfo
import com.myreader.app.update.UpdateUiState
import java.util.Locale

@Composable
fun UpdateAvailableBanner(
    info: AppUpdateInfo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalReaderPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = palette.accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.accent)
            ) {
                Icon(
                    imageVector = Icons.Default.SystemUpdate,
                    contentDescription = "새 버전 업데이트",
                    tint = palette.onAccent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "글숨 v${info.versionName} 새 버전 출시",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.ink
                )
                Text(
                    text = "탭하여 변경 사항을 확인하고 바로 업데이트하세요",
                    fontSize = 11.sp,
                    color = palette.mutedInk
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.accent
            ) {
                Text(
                    text = "업데이트",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.onAccent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
fun AppUpdateDialogHost(
    updateState: UpdateUiState,
    onDismiss: () -> Unit,
    onStartDownload: (AppUpdateInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onSkipVersion: (String) -> Unit,
    onProceedInstall: () -> Unit,
    onOpenReleasePage: (String) -> Unit
) {
    val palette = LocalReaderPalette.current

    when (updateState) {
        UpdateUiState.Idle -> Unit

        UpdateUiState.Checking -> {
            AlertDialog(
                onDismissRequest = {},
                containerColor = palette.surfaceElevated,
                titleContentColor = palette.ink,
                textContentColor = palette.ink,
                title = { Text("업데이트 확인 중", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        CircularProgressIndicator(
                            color = palette.accent,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = "글숨 최신 버전을 확인하고 있습니다...",
                            fontSize = 13.sp,
                            color = palette.mutedInk
                        )
                    }
                },
                confirmButton = {}
            )
        }

        is UpdateUiState.UpToDate -> {
            if (!updateState.showDialog) return
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = palette.surfaceElevated,
                titleContentColor = palette.ink,
                textContentColor = palette.ink,
                title = { Text("최신 버전입니다", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
                text = {
                    Text(
                        text = updateState.message,
                        fontSize = 13.sp,
                        color = palette.mutedInk
                    )
                },
                confirmButton = {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        )
                    ) {
                        Text("확인")
                    }
                }
            )
        }

        is UpdateUiState.Available -> {
            if (!updateState.showDialog) return
            val info = updateState.info
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = palette.surfaceElevated,
                titleContentColor = palette.ink,
                textContentColor = palette.ink,
                icon = {
                    Icon(
                        imageVector = Icons.Default.NewReleases,
                        contentDescription = null,
                        tint = palette.accent
                    )
                },
                title = {
                    Text(
                        text = info.releaseTitle,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "v${updateState.currentVersion}  →  v${info.versionName}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.accent
                                )
                                if (info.apkSizeBytes > 0L) {
                                    Text(
                                        text = formatMegabytes(info.apkSizeBytes),
                                        fontSize = 11.sp,
                                        color = palette.mutedInk
                                    )
                                }
                            }
                        }

                        if (info.releaseNotes.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = info.releaseNotes,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = palette.ink
                                )
                            }
                        } else {
                            Text(
                                text = "새로운 기능과 안정성 개선이 포함된 글숨 업데이트가 준비되었습니다.",
                                fontSize = 13.sp,
                                color = palette.mutedInk
                            )
                        }

                        Text(
                            text = "지금 업데이트를 누르면 브라우저에서 최신 APK를 내려받아 바로 설치할 수 있습니다.",
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = palette.mutedInk
                        )

                        TextButton(
                            onClick = { onSkipVersion(info.versionTag) },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("이 버전 건너뛰기", fontSize = 12.sp, color = palette.mutedInk)
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("나중에", color = palette.mutedInk)
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { onStartDownload(info) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        )
                    ) {
                        Text(if (info.apkDownloadUrl != null) "지금 업데이트" else "릴리스 페이지 열기")
                    }
                }
            )
        }

        is UpdateUiState.Downloading -> {
            val progress = updateState.progress
            AlertDialog(
                onDismissRequest = {},
                containerColor = palette.surfaceElevated,
                titleContentColor = palette.ink,
                textContentColor = palette.ink,
                title = {
                    Text(
                        text = "글숨 v${updateState.info.versionName} 다운로드 중",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress },
                                color = palette.accent,
                                trackColor = palette.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${formatMegabytes(updateState.downloadedBytes)} / ${formatMegabytes(updateState.totalBytes)}",
                                    fontSize = 12.sp,
                                    color = palette.mutedInk
                                )
                                Text(
                                    text = "${(progress * 100).toInt()}%",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.accent
                                )
                            }
                        } else {
                            LinearProgressIndicator(
                                color = palette.accent,
                                trackColor = palette.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                            Text(
                                text = "${formatMegabytes(updateState.downloadedBytes)} 다운로드됨...",
                                fontSize = 12.sp,
                                color = palette.mutedInk
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = onCancelDownload) {
                        Text("취소", color = palette.mutedInk)
                    }
                }
            )
        }

        is UpdateUiState.ReadyToInstall -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = palette.surfaceElevated,
                titleContentColor = palette.ink,
                textContentColor = palette.ink,
                title = {
                    Text(
                        text = if (updateState.needsInstallPermission) "앱 설치 권한이 필요합니다" else "업데이트 설치 준비 완료",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                },
                text = {
                    Text(
                        text = if (updateState.needsInstallPermission) {
                            "글숨 v${updateState.info.versionName} 설치를 위해 안드로이드 설정에서 '이 출처 허용'을 켜 주세요. 허용 후 돌아오면 설치가 자동으로 이어집니다."
                        } else {
                            "글숨 v${updateState.info.versionName} 다운로드가 완료되었습니다. 설치 화면이 나타나지 않았다면 아래 버튼을 눌러 설치를 진행해 주세요."
                        },
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.mutedInk
                    )
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("닫기", color = palette.mutedInk)
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onProceedInstall,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        )
                    ) {
                        Text(if (updateState.needsInstallPermission) "권한 허용하러 가기" else "지금 설치")
                    }
                }
            )
        }

        is UpdateUiState.Error -> {
            if (!updateState.showDialog) return
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = palette.surfaceElevated,
                titleContentColor = palette.ink,
                textContentColor = palette.ink,
                title = { Text("업데이트 확인 실패", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
                text = {
                    Text(
                        text = updateState.message,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.mutedInk
                    )
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("닫기", color = palette.mutedInk)
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onDismiss()
                            onOpenReleasePage(updateState.releasePageUrl)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        )
                    ) {
                        Text("GitHub에서 보기")
                    }
                }
            )
        }
    }
}

private fun formatMegabytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
