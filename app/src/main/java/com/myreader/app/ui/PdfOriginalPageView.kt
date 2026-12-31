package com.myreader.app.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myreader.app.model.AnnotationItem
import com.myreader.app.model.CropMargins
import com.myreader.app.model.ParsedDocument
import com.myreader.app.model.SpeechSegment
import com.myreader.app.model.TextRect
import com.myreader.app.ui.theme.LocalReaderPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android 내장 PdfRenderer를 이용한 원본 PDF 페이지 뷰.
 * - 현재 낭독 중인 문단/각주의 좌표 위에 실시간 반투명 형광펜 오버레이
 * - 사용자 하이라이트 색상 오버레이
 * - 시각적 여백 자르기(Margin Crop) 점선 가이드 및 실시간 조절
 * - 원본 페이지 위 문장 더블탭 시 해당 위치부터 즉시 낭독
 */
@Composable
fun PdfOriginalPageView(
    document: ParsedDocument,
    segments: List<SpeechSegment>,
    currentSegmentIndex: Int,
    annotations: List<AnnotationItem>,
    cropMargins: CropMargins,
    isCropEditMode: Boolean,
    onDoubleTapSegment: (Int) -> Unit,
    onLongPressSegment: (SpeechSegment) -> Unit,
    onSaveCropMargins: (CropMargins) -> Unit,
    onCancelCropEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalReaderPalette.current
    val filePath = document.localFilePath
    val listState = rememberLazyListState()

    if (filePath == null || !File(filePath).exists()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "원본 PDF 파일을 찾을 수 없습니다.",
                color = palette.mutedInk,
                fontSize = 14.sp
            )
        }
        return
    }

    val pdfHolder = remember(filePath) {
        runCatching {
            val fd = ParcelFileDescriptor.open(File(filePath), ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(fd)
            PdfRendererHolder(fd, renderer, Mutex())
        }.getOrNull()
    }

    DisposableEffect(pdfHolder) {
        onDispose {
            pdfHolder?.close()
        }
    }

    if (pdfHolder == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("PDF 렌더러를 열 수 없습니다.", color = palette.mutedInk)
        }
        return
    }

    val currentSegment = segments.getOrNull(currentSegmentIndex)
    val activePage = currentSegment?.pageIndex

    val activeRects: List<TextRect> = remember(currentSegment, document) {
        if (currentSegment == null) emptyList()
        else if (currentSegment.isFootnote) {
            currentSegment.footnoteNumber?.let { document.footnotes[it]?.rects }.orEmpty()
        } else {
            currentSegment.rects.ifEmpty {
                document.paragraphs.getOrNull(currentSegment.paragraphIndex)?.rects.orEmpty()
            }
        }
    }

    LaunchedEffect(activePage, currentSegmentIndex) {
        if (activePage != null && activePage in 0 until pdfHolder.pageCount) {
            val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activePage }
            val firstRect = activeRects.firstOrNull { it.pageIndex == activePage }
            if (itemInfo == null) {
                val targetOffset = if (firstRect != null && firstRect.top > 0.35f) {
                    ((firstRect.top - 0.2f) * 1200f).toInt().coerceAtLeast(0)
                } else {
                    0
                }
                listState.animateScrollToItem(activePage, targetOffset)
            } else if (firstRect != null) {
                val rectY = itemInfo.offset + (firstRect.top * itemInfo.size).toInt()
                val viewportHeight = listState.layoutInfo.viewportEndOffset
                if (rectY < 0 || rectY > (viewportHeight * 0.82f).toInt()) {
                    val desiredOffset = ((firstRect.top * itemInfo.size) - (viewportHeight * 0.28f)).toInt().coerceAtLeast(0)
                    listState.animateScrollToItem(activePage, desiredOffset)
                }
            }
        }
    }

    var draftCrop by remember(cropMargins, isCropEditMode) { mutableStateOf(cropMargins) }

    Column(modifier = modifier.fillMaxSize()) {
        if (isCropEditMode) {
            CropEditorBar(
                margins = draftCrop,
                onChange = { draftCrop = it },
                onApply = { onSaveCropMargins(draftCrop) },
                onReset = { draftCrop = CropMargins() },
                onCancel = onCancelCropEdit
            )
        }

        val annotationRectsByPage: Map<Int, List<Pair<TextRect, Color>>> = remember(annotations, segments, document) {
            val map = mutableMapOf<Int, MutableList<Pair<TextRect, Color>>>()
            for (ann in annotations) {
                val segRects = segments.firstOrNull {
                    !it.isFootnote &&
                        it.paragraphIndex == ann.paragraphIndex &&
                        it.sentenceIndexInParagraph == ann.sentenceIndex
                }?.rects.orEmpty()
                val rects = segRects.ifEmpty {
                    document.paragraphs.getOrNull(ann.paragraphIndex)?.rects.orEmpty()
                }
                val color = Color(ann.color.hex).copy(alpha = 0.34f)
                for (r in rects) {
                    map.getOrPut(r.pageIndex) { mutableListOf() }.add(r to color)
                }
            }
            map
        }

        var zoomScale by remember { mutableFloatStateOf(1f) }
        var panOffsetX by remember { mutableFloatStateOf(0f) }
        var panOffsetY by remember { mutableFloatStateOf(0f) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pointerCount = event.changes.count { it.pressed }
                            if (pointerCount >= 2 || zoomScale > 1.02f) {
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                if (zoom != 1f || (zoomScale > 1.02f && pan != Offset.Zero)) {
                                    val newScale = (zoomScale * zoom).coerceIn(1f, 3.5f)
                                    if (newScale <= 1.01f) {
                                        zoomScale = 1f
                                        panOffsetX = 0f
                                        panOffsetY = 0f
                                    } else {
                                        zoomScale = newScale
                                        val maxX = (size.width * (newScale - 1f)) * 0.5f
                                        val maxY = (size.height * (newScale - 1f)) * 0.5f
                                        panOffsetX = (panOffsetX + pan.x).coerceIn(-maxX, maxX)
                                        panOffsetY = (panOffsetY + pan.y).coerceIn(-maxY, maxY)
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            LazyColumn(
                state = listState,
                userScrollEnabled = zoomScale <= 1.02f,
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffsetX
                        translationY = panOffsetY
                    }
            ) {
                items(pdfHolder.pageCount, key = { it }) { pageIdx ->
                    fun findHitSegmentIdx(nx: Float, ny: Float): Int {
                        val hitSegIdx = segments.indexOfFirst { seg ->
                            !seg.isFootnote && seg.rects.any { r ->
                                r.pageIndex == pageIdx &&
                                    nx in (r.left - 0.02f)..(r.right + 0.02f) &&
                                    ny in (r.top - 0.015f)..(r.bottom + 0.015f)
                            }
                        }
                        if (hitSegIdx >= 0) return hitSegIdx
                        val hitPara = document.paragraphs.firstOrNull { para ->
                            para.rects.any { r ->
                                r.pageIndex == pageIdx &&
                                    nx in (r.left - 0.03f)..(r.right + 0.03f) &&
                                    ny in (r.top - 0.02f)..(r.bottom + 0.02f)
                            }
                        }
                        return if (hitPara != null) {
                            segments.indexOfFirst { it.paragraphIndex == hitPara.index && !it.isFootnote }
                        } else {
                            -1
                        }
                    }

                    PdfPageCard(
                        holder = pdfHolder,
                        pageIndex = pageIdx,
                        activeRects = activeRects.filter { it.pageIndex == pageIdx },
                        annotationRects = annotationRectsByPage[pageIdx].orEmpty(),
                        cropMargins = if (isCropEditMode) draftCrop else cropMargins,
                        showCropGuides = isCropEditMode || !cropMargins.isDefault,
                        onDoubleTapNormalized = { nx, ny ->
                            val idx = findHitSegmentIdx(nx, ny)
                            if (idx >= 0) onDoubleTapSegment(idx)
                        },
                        onLongPressNormalized = { nx, ny ->
                            val idx = findHitSegmentIdx(nx, ny)
                            val seg = segments.getOrNull(idx)
                            if (seg != null) onLongPressSegment(seg)
                        }
                    )
                }
            }

            if (zoomScale > 1.05f) {
                Surface(
                    onClick = {
                        zoomScale = 1f
                        panOffsetX = 0f
                        panOffsetY = 0f
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.68f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                ) {
                    Text(
                        text = String.format(java.util.Locale.US, "%.1fx · 원래 크기", zoomScale),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfPageCard(
    holder: PdfRendererHolder,
    pageIndex: Int,
    activeRects: List<TextRect>,
    annotationRects: List<Pair<TextRect, Color>>,
    cropMargins: CropMargins,
    showCropGuides: Boolean,
    onDoubleTapNormalized: (Float, Float) -> Unit,
    onLongPressNormalized: (Float, Float) -> Unit
) {
    val palette = LocalReaderPalette.current
    var rendered by remember(holder, pageIndex) { mutableStateOf<RenderedPage?>(null) }
    LaunchedEffect(holder, pageIndex) {
        rendered = holder.renderPage(pageIndex)
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        shadowElevation = 2.dp,
        color = Color.White,
        modifier = Modifier.fillMaxWidth()
    ) {
        val pageData = rendered
        if (pageData == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.707f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = palette.accent)
            }
        } else {
            val latestOnDoubleTap by rememberUpdatedState(onDoubleTapNormalized)
            val latestOnLongPress by rememberUpdatedState(onLongPressNormalized)
            val ratio = pageData.bitmap.width.toFloat() / pageData.bitmap.height.toFloat().coerceAtLeast(1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio)
                    .pointerInput(pageIndex) {
                        detectTapGestures(
                            onDoubleTap = { offset ->
                                val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                                latestOnDoubleTap(nx, ny)
                            },
                            onLongPress = { offset ->
                                val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                                latestOnLongPress(nx, ny)
                            }
                        )
                    }
            ) {
                Image(
                    bitmap = pageData.bitmap.asImageBitmap(),
                    contentDescription = "${pageIndex + 1}페이지",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )

                Canvas(modifier = Modifier.fillMaxSize()) {
                    // 1. 사용자 하이라이트 오버레이 (Multiply 블렌드로 검은 글자 선명도 유지)
                    for ((rect, color) in annotationRects) {
                        drawRect(
                            color = color,
                            topLeft = Offset(rect.left * size.width, rect.top * size.height),
                            size = Size(
                                ((rect.right - rect.left) * size.width).coerceAtLeast(4f),
                                ((rect.bottom - rect.top) * size.height).coerceAtLeast(4f)
                            ),
                            blendMode = BlendMode.Multiply
                        )
                    }

                    // 2. 현재 낭독 중인 문장/각주 형광펜 오버레이 (밝은 노랑 + Multiply 블렌드)
                    val activeColor = Color(0xFFFFEE58).copy(alpha = 0.65f)
                    for (rect in activeRects) {
                        drawRect(
                            color = activeColor,
                            topLeft = Offset(rect.left * size.width, rect.top * size.height),
                            size = Size(
                                ((rect.right - rect.left) * size.width).coerceAtLeast(4f),
                                ((rect.bottom - rect.top) * size.height).coerceAtLeast(4f)
                            ),
                            blendMode = BlendMode.Multiply
                        )
                    }

                    // 3. 여백 자르기(Margin Crop) 점선 가이드
                    if (showCropGuides) {
                        val l = cropMargins.left * size.width
                        val t = cropMargins.top * size.height
                        val r = cropMargins.right * size.width
                        val b = cropMargins.bottom * size.height
                        val mask = Color.Black.copy(alpha = 0.16f)

                        if (t > 0f) drawRect(mask, Offset.Zero, Size(size.width, t))
                        if (b < size.height) drawRect(mask, Offset(0f, b), Size(size.width, size.height - b))
                        if (l > 0f) drawRect(mask, Offset(0f, t), Size(l, b - t))
                        if (r < size.width) drawRect(mask, Offset(r, t), Size(size.width - r, b - t))

                        drawRect(
                            color = palette.accent,
                            topLeft = Offset(l, t),
                            size = Size((r - l).coerceAtLeast(1f), (b - t).coerceAtLeast(1f)),
                            style = Stroke(
                                width = 3f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                            )
                        )
                    }
                }

                Surface(
                    color = Color.Black.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "${pageIndex + 1} / ${holder.pageCount}",
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CropEditorBar(
    margins: CropMargins,
    onChange: (CropMargins) -> Unit,
    onApply: () -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit
) {
    val palette = LocalReaderPalette.current
    Surface(
        color = palette.surfaceElevated,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(
                text = "PDF 여백 자르기 (머리글 · 쪽번호 영역 제외)",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = palette.ink
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("상단 ${(margins.top * 100).toInt()}%", fontSize = 11.sp, color = palette.mutedInk)
                Slider(
                    value = margins.top,
                    onValueChange = { v -> onChange(margins.copy(top = v.coerceAtMost(margins.bottom - 0.2f))) },
                    valueRange = 0f..0.35f,
                    modifier = Modifier.weight(1f)
                )
                Text("하단 ${((1f - margins.bottom) * 100).toInt()}%", fontSize = 11.sp, color = palette.mutedInk)
                Slider(
                    value = 1f - margins.bottom,
                    onValueChange = { v -> onChange(margins.copy(bottom = (1f - v).coerceAtLeast(margins.top + 0.2f))) },
                    valueRange = 0f..0.35f,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onReset, modifier = Modifier.weight(1f)) {
                    Text("초기화", fontSize = 12.sp)
                }
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                    Text("취소", fontSize = 12.sp)
                }
                Button(
                    onClick = onApply,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("적용", fontSize = 12.sp)
                }
            }
        }
    }
}

private data class RenderedPage(val bitmap: Bitmap)

private class PdfRendererHolder(
    private val fd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    private val mutex: Mutex
) {
    val pageCount: Int = renderer.pageCount
    private val pageCache = LruCache<Int, Bitmap>(8)

    suspend fun renderPage(index: Int): RenderedPage? = withContext(Dispatchers.IO) {
        if (index !in 0 until pageCount) return@withContext null
        pageCache.get(index)?.let { cached ->
            if (!cached.isRecycled) return@withContext RenderedPage(cached)
        }
        mutex.withLock {
            pageCache.get(index)?.let { cached ->
                if (!cached.isRecycled) return@withLock RenderedPage(cached)
            }
            runCatching {
                renderer.openPage(index).use { page ->
                    val targetWidth = 1080
                    val scale = targetWidth.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                    val targetHeight = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    pageCache.put(index, bmp)
                    RenderedPage(bmp)
                }
            }.getOrNull()
        }
    }

    fun close() {
        pageCache.evictAll()
        runCatching { renderer.close() }
        runCatching { fd.close() }
    }
}
