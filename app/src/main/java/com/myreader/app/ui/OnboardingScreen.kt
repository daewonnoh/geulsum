package com.myreader.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myreader.app.R
import com.myreader.app.model.ReaderThemeMode
import com.myreader.app.ui.theme.LocalReaderPalette
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    themeMode: ReaderThemeMode,
    onFinish: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val pagerState = rememberPagerState(pageCount = { 4 })
    val scope = rememberCoroutineScope()
    var notifGranted by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifGranted = granted
    }

    val isLastPage = pagerState.currentPage == 3

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        // Top bar: skip button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onFinish) {
                Text(
                    text = "건너뛰기",
                    color = palette.mutedInk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Main pager
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Top
            ) {
                Spacer(modifier = Modifier.height(8.dp))

                // Illustration Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.divider, RoundedCornerShape(28.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    when (page) {
                        0 -> LogoIllustration()
                        1 -> FormatsIllustration(palette.background, palette.divider, palette.accent)
                        2 -> HighlightIllustration(palette.background, palette.divider, palette.accent, palette.ink)
                        else -> ReadyIllustration(palette.background, palette.divider, palette.accent)
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                when (page) {
                    0 -> {
                        Text(
                            text = "글숨",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.ink
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "PDF · DOCX · HWPX 학술 논문을 귀로 듣고 눈으로 따라가는 무료 음성 리더예요.",
                            fontSize = 16.sp,
                            lineHeight = 25.sp,
                            color = palette.mutedInk
                        )
                    }
                    1 -> {
                        Text(
                            text = "논문 구조에 맞춰 읽어요",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.ink
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "2단 편집과 각주를 자동으로 구분하고, 한자 병기와 내주 인용을 깔끔하게 걸러 읽어줘요.",
                            fontSize = 16.sp,
                            lineHeight = 25.sp,
                            color = palette.mutedInk
                        )
                    }
                    2 -> {
                        Text(
                            text = "눈과 귀로 함께 읽고 기록해요",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.ink
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "원본 페이지와 텍스트 보기를 자유롭게 전환하고, 형광펜과 음성 메모를 남길 수 있어요.",
                            fontSize = 16.sp,
                            lineHeight = 25.sp,
                            color = palette.mutedInk
                        )
                    }
                    else -> {
                        Text(
                            text = "바로 시작할 준비가 됐어요",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.ink
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "권한을 허용하지 않아도 바로 쓸 수 있어요.",
                            fontSize = 13.sp,
                            color = palette.mutedInk
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        // Card 1: Voice engine
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.surface,
                            border = androidx.compose.foundation.BorderStroke(1.dp, palette.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                    Text("오프라인 음성 엔진", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.ink)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    "기본 Edge 음성이 바로 동작하며, 설정에서 Supertonic 3 · 2를 내려받아 인터넷 없이 들을 수 있어요.",
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = palette.mutedInk
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Card 2: Privacy & optional notification
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.surface,
                            border = androidx.compose.foundation.BorderStroke(1.dp, palette.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Rounded.Notifications, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                        Text("재생 알림 (선택)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.ink)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        "모든 문서·메모는 기기 안에만 저장돼요.",
                                        fontSize = 12.sp,
                                        color = palette.mutedInk
                                    )
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifGranted) {
                                    OutlinedButton(
                                        onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("허용", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Page indicator dots
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(4) { i ->
                val selected = pagerState.currentPage == i
                val width by animateDpAsState(if (selected) 24.dp else 8.dp, label = "dot")
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .height(8.dp)
                        .width(width)
                        .clip(CircleShape)
                        .background(if (selected) palette.accent else palette.divider)
                )
            }
        }

        // Bottom CTA button
        Button(
            onClick = {
                if (isLastPage) {
                    onFinish()
                } else {
                    scope.launch {
                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                    }
                }
            },
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text(
                text = if (isLastPage) "시작하기" else "다음",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun LogoIllustration() {
    Box(
        modifier = Modifier
            .size(116.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(Color(0xFF3730A3).copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.mipmap.ic_launcher),
            contentDescription = "글숨 앱 로고",
            modifier = Modifier
                .size(92.dp)
                .clip(RoundedCornerShape(24.dp)),
            contentScale = ContentScale.Crop
        )
    }
}

@Composable
private fun FormatsIllustration(bg: Color, border: Color, accent: Color) {
    Column(
        modifier = Modifier
            .width(230.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        listOf(
            "PDF" to Color(0xFFDC2626),
            "DOCX" to Color(0xFF2563EB),
            "HWPX" to Color(0xFF0284C7)
        ).forEach { (label, color) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(50.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(color.copy(alpha = 0.15f))
                        .padding(vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.25f))
                )
            }
        }
    }
}

@Composable
private fun HighlightIllustration(bg: Color, border: Color, accent: Color, ink: Color) {
    Column(
        modifier = Modifier
            .width(240.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFFFDE047))
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(accent.copy(alpha = 0.18f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text("각주 1", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
        Box(modifier = Modifier.fillMaxWidth(0.92f).height(8.dp).clip(CircleShape).background(ink.copy(alpha = 0.22f)))
        Box(modifier = Modifier.fillMaxWidth(0.75f).height(8.dp).clip(CircleShape).background(ink.copy(alpha = 0.16f)))
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent),
                contentAlignment = Alignment.Center
            ) {
                Text("▶", color = Color.White, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun ReadyIllustration(bg: Color, border: Color, accent: Color) {
    Column(
        modifier = Modifier
            .width(220.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Shield, contentDescription = null, tint = accent, modifier = Modifier.size(30.dp))
        }
        Text("기기 내부 100% 로컬 처리", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent)
    }
}
