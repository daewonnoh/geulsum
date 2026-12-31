package com.myreader.app.parser

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.myreader.app.model.CropMargins
import com.myreader.app.model.ParsedDocument
import com.myreader.app.model.TextRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Google ML Kit 온디바이스 한국어 OCR 기반 PDF 파서 (무료 · 100% 오프라인).
 * ToUnicode CMap이 손상된 국내 학술 PDF(HWP/KCI)나 스캔 PDF의 텍스트와
 * 줄/단어별 바운딩 박스 좌표를 복원하여 PdfLayoutAnalyzer로 구조화합니다.
 */
object PdfOcrParser {

    suspend fun parse(
        file: File,
        documentId: String,
        title: String,
        cropMargins: CropMargins = CropMargins(),
        onProgress: (currentPage: Int, totalPages: Int) -> Unit = { _, _ -> }
    ): ParsedDocument = parseHybrid(
        file = file,
        documentId = documentId,
        title = title,
        pdfBoxPagesLines = null,
        cropMargins = cropMargins,
        onProgress = onProgress
    )

    /**
     * 하이브리드 PDF 복원:
     * - pdfBoxPagesLines가 주어지면 정상 폰트 줄은 PDFBox 원문(영문·숫자 오타 0%)을 그대로 유지하고,
     *   비표준 한컴 폰트(*신명, *한양, *HCI, RKSJ)나 손상 줄만 고해상도(2100px) ML Kit OCR로 교체합니다.
     * - 교체 시에도 PDFBox의 정상 영문 토큰(AI, LLM 등)으로 OCR의 AL/AT 오인식을 교차 보정합니다.
     */
    suspend fun parseHybrid(
        file: File,
        documentId: String,
        title: String,
        pdfBoxPagesLines: List<List<PdfLineInfo>>?,
        pagesImageRects: List<List<TextRect>>? = null,
        cropMargins: CropMargins = CropMargins(),
        onProgress: (currentPage: Int, totalPages: Int) -> Unit = { _, _ -> }
    ): ParsedDocument = withContext(Dispatchers.IO) {
        val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        val allPagesLines = mutableListOf<List<PdfLineInfo>>()
        val boxDocSplitX = pdfBoxPagesLines?.let { PdfLayoutAnalyzer.detectDocumentSplitX(it) }

        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                val pageCount = renderer.pageCount
                for (pageIndex in 0 until pageCount) {
                    val boxLines = pdfBoxPagesLines?.getOrNull(pageIndex)
                    val pageCharCount = boxLines?.sumOf { it.text.length } ?: 0
                    val hasRiskyOnPage = boxLines?.any { it.hasRiskyFont } ?: true
                    val needsPageOcr = boxLines == null || pageCharCount < 35 || hasRiskyOnPage

                    onProgress(pageIndex + 1, pageCount)

                    if (!needsPageOcr && boxLines != null) {
                        allPagesLines.add(boxLines)
                        continue
                    }

                    val pageLines = mutableListOf<PdfLineInfo>()
                    val bmp = renderer.openPage(pageIndex).use { page ->
                        val targetWidth = 2100
                        val scale = targetWidth.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                        val targetHeight = (page.height * scale).toInt().coerceAtLeast(1)
                        Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888).apply {
                            eraseColor(Color.WHITE)
                            page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }

                    try {
                        val bmpW = bmp.width.toFloat().coerceAtLeast(1f)
                        val bmpH = bmp.height.toFloat().coerceAtLeast(1f)
                        val image = InputImage.fromBitmap(bmp, 0)
                        val visionText = recognizer.process(image).await()

                        for (block in visionText.textBlocks) {
                            for (line in block.lines) {
                                val lineBox = line.boundingBox ?: continue
                                val rawText = line.text.trim()
                                if (rawText.isEmpty()) continue

                                val l = (lineBox.left / bmpW).coerceIn(0f, 1f)
                                val t = (lineBox.top / bmpH).coerceIn(0f, 1f)
                                val r = (lineBox.right / bmpW).coerceIn(0f, 1f)
                                val b = (lineBox.bottom / bmpH).coerceIn(0f, 1f)
                                val estFontSize = ((lineBox.height() / bmpH) * 800f).coerceIn(6f, 48f)

                                val charRects = ArrayList<TextRect?>(rawText.length)
                                val elements = line.elements
                                if (elements.isNotEmpty()) {
                                    // 2단 논문에서 ML Kit이 좌·우 열을 한 줄로 묶은 경우, 단어 간 큰 수평 간격에서 분리
                                    val estFontNorm = (lineBox.height() / bmpW).coerceIn(0.008f, 0.04f)
                                    val splitThreshold = (estFontNorm * 1.15f).coerceIn(0.014f, 0.022f)
                                    val segSb = StringBuilder()
                                    val segCharRects = ArrayList<TextRect?>()
                                    var segLeft = 1f
                                    var segTop = 1f
                                    var segRight = 0f
                                    var segBottom = 0f
                                    var prevElRight = Float.NaN

                                    fun flushOcrSegment() {
                                        val assembled = segSb.toString().trim()
                                        if (assembled.isNotEmpty()) {
                                            pageLines.add(
                                                PdfLineInfo(
                                                    pageIndex = pageIndex,
                                                    text = assembled,
                                                    left = segLeft.coerceIn(0f, 1f),
                                                    top = segTop.coerceIn(0f, 1f),
                                                    right = segRight.coerceIn(0f, 1f),
                                                    bottom = segBottom.coerceIn(0f, 1f),
                                                    fontSize = estFontSize,
                                                    charRects = segCharRects.toList()
                                                )
                                            )
                                        }
                                        segSb.clear()
                                        segCharRects.clear()
                                        segLeft = 1f
                                        segTop = 1f
                                        segRight = 0f
                                        segBottom = 0f
                                        prevElRight = Float.NaN
                                    }

                                    for (el in elements) {
                                        val elText = el.text
                                        val eb = el.boundingBox
                                        val elRect = if (eb != null) {
                                            TextRect(
                                                pageIndex = pageIndex,
                                                left = (eb.left / bmpW).coerceIn(0f, 1f),
                                                top = (eb.top / bmpH).coerceIn(0f, 1f),
                                                right = (eb.right / bmpW).coerceIn(0f, 1f),
                                                bottom = (eb.bottom / bmpH).coerceIn(0f, 1f)
                                            )
                                        } else {
                                            TextRect(pageIndex, l, t, r, b)
                                        }
                                        if (!prevElRight.isNaN() && (elRect.left - prevElRight) >= splitThreshold) {
                                            flushOcrSegment()
                                        }
                                        if (segSb.isNotEmpty()) {
                                            segSb.append(' ')
                                            segCharRects.add(null)
                                        }
                                        segSb.append(elText)
                                        for (ch in elText) {
                                            segCharRects.add(if (ch.isWhitespace()) null else elRect)
                                        }
                                        segLeft = minOf(segLeft, elRect.left)
                                        segTop = minOf(segTop, elRect.top)
                                        segRight = maxOf(segRight, elRect.right)
                                        segBottom = maxOf(segBottom, elRect.bottom)
                                        prevElRight = maxOf(if (prevElRight.isNaN()) elRect.right else prevElRight, elRect.right)
                                    }
                                    flushOcrSegment()
                                } else {
                                    val fallback = TextRect(pageIndex, l, t, r, b)
                                    for (ch in rawText) {
                                        charRects.add(if (ch.isWhitespace()) null else fallback)
                                    }
                                    pageLines.add(
                                        PdfLineInfo(
                                            pageIndex = pageIndex,
                                            text = rawText,
                                            left = l,
                                            top = t,
                                            right = r,
                                            bottom = b,
                                            fontSize = estFontSize,
                                            charRects = charRects
                                        )
                                    )
                                }
                            }
                        }
                    } finally {
                        bmp.recycle()
                    }
                    val ocrSplitX = PdfLayoutAnalyzer.detectPageGutter(pageLines, boxDocSplitX)?.splitX ?: boxDocSplitX
                    val mergedOcrLines = PdfParser.mergeLineFragments(pageLines, ocrSplitX)
                    val pageImgRects = pagesImageRects?.getOrNull(pageIndex).orEmpty()
                    if (boxLines != null && boxLines.isNotEmpty() && pageCharCount >= 35) {
                        allPagesLines.add(mergeBoxAndOcrLines(boxLines, mergedOcrLines, pageImgRects))
                    } else {
                        allPagesLines.add(
                            mergedOcrLines.filterNot {
                                isInsideImageRects(it, pageImgRects) || isLikelyOcrGarbage(it.text)
                            }
                        )
                    }
                }
            }
        }
        runCatching { recognizer.close() }

        PdfLayoutAnalyzer.analyze(
            pagesLines = allPagesLines,
            documentId = documentId,
            title = title,
            localFilePath = file.absolutePath,
            cropMargins = cropMargins
        )
    }

    /**
     * 같은 페이지의 PDFBox 줄과 OCR 줄을 Y좌표 기준으로 대조하여:
     * - 정상 폰트 줄은 PDFBox 원문 유지
     * - 비표준 한컴 폰트/손상 줄은 OCR 텍스트로 교체하되, 영문 약어(AI 등)는 PDFBox로 교차 보정
     */
    internal fun mergeBoxAndOcrLines(
        boxLines: List<PdfLineInfo>,
        ocrLines: List<PdfLineInfo>,
        imageRects: List<TextRect> = emptyList()
    ): List<PdfLineInfo> {
        if (ocrLines.isEmpty()) return boxLines
        val result = mutableListOf<PdfLineInfo>()
        val usedOcr = BooleanArray(ocrLines.size)

        for (bLine in boxLines) {
            if (!bLine.hasRiskyFont) {
                result.add(bLine)
                // 대응하는 OCR 줄은 사용 처리 (2단 열 충돌 방지를 위해 X좌표 겹침도 함께 확인)
                val bMid = (bLine.top + bLine.bottom) * 0.5f
                val bH = (bLine.bottom - bLine.top).coerceAtLeast(0.012f)
                ocrLines.forEachIndexed { idx, oLine ->
                    val oMid = (oLine.top + oLine.bottom) * 0.5f
                    if (kotlin.math.abs(bMid - oMid) <= bH * 0.85f && hasHorizontalOverlap(bLine, oLine)) {
                        usedOcr[idx] = true
                    }
                }
            } else {
                val bMid = (bLine.top + bLine.bottom) * 0.5f
                val bH = (bLine.bottom - bLine.top).coerceAtLeast(0.012f)
                val matchedIdx = ocrLines.indices.firstOrNull { idx ->
                    !usedOcr[idx] &&
                        kotlin.math.abs(((ocrLines[idx].top + ocrLines[idx].bottom) * 0.5f) - bMid) <= bH * 1.1f &&
                        hasHorizontalOverlap(bLine, ocrLines[idx])
                }
                if (matchedIdx != null) {
                    usedOcr[matchedIdx] = true
                    val oLine = ocrLines[matchedIdx]
                    val corrected = correctOcrEnglishTokens(oLine.text, bLine.text)
                    result.add(
                        oLine.copy(
                            text = corrected,
                            fontSize = bLine.fontSize,
                            superscriptRefs = bLine.superscriptRefs
                        )
                    )
                } else {
                    result.add(bLine)
                }
            }
        }
        // PDFBox에서 완전히 누락된 줄이라도 이미지 영역 내부이거나 가비지 OCR 텍스트면 제외
        ocrLines.forEachIndexed { idx, oLine ->
            if (!usedOcr[idx] &&
                oLine.text.isNotBlank() &&
                !isInsideImageRects(oLine, imageRects) &&
                !isLikelyOcrGarbage(oLine.text)
            ) {
                result.add(oLine)
            }
        }
        return result
    }

    internal fun hasHorizontalOverlap(a: PdfLineInfo, b: PdfLineInfo): Boolean {
        val interL = maxOf(a.left, b.left)
        val interR = minOf(a.right, b.right)
        if (interR <= interL) return false
        val minW = minOf(a.right - a.left, b.right - b.left).coerceAtLeast(0.01f)
        return (interR - interL) / minW >= 0.25f
    }

    internal fun isInsideImageRects(line: PdfLineInfo, imageRects: List<TextRect>): Boolean {
        if (imageRects.isEmpty()) return false
        val lineArea = ((line.right - line.left).coerceAtLeast(0.001f)) *
            ((line.bottom - line.top).coerceAtLeast(0.001f))
        for (img in imageRects) {
            val interL = maxOf(line.left, img.left)
            val interT = maxOf(line.top, img.top)
            val interR = minOf(line.right, img.right)
            val interB = minOf(line.bottom, img.bottom)
            if (interR > interL && interB > interT) {
                val interArea = (interR - interL) * (interB - interT)
                if (interArea / lineArea >= 0.40f) return true
            }
        }
        return false
    }

    /**
     * 옛날 세로쓰기 신문 스캔/도표 이미지에서 OCR이 만들어내는 깨진 문자열을 감지합니다.
     * 예: "E교피. 엔당 슬R#들도 #H)의 3화...", "#다 이였의 #m은", "r로 보른(파<스", "pARobo"
     */
    internal fun isLikelyOcrGarbage(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        // <그림 1>, <표 2>, <국문초록> 등 정상 꺾쇠 캡션은 제거한 뒤 기호 오염도를 계산
        val sanitized = trimmed.replace(Regex("<(?:그림|표|도표|국문\\s*초록|영문\\s*초록|초록|Figure|Fig\\.|Table)[^>]{0,20}>", RegexOption.IGNORE_CASE), "")
        val weirdSymbolCount = sanitized.count { it in "#<>\\|~^_`" }
        if (weirdSymbolCount >= 2) return true
        if (sanitized.startsWith("#") || (sanitized.startsWith("<") && weirdSymbolCount >= 1 && sanitized.length <= 20)) {
            return true
        }
        val tokens = sanitized.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return true
        val mixedGarbageTokens = tokens.count { tok ->
            val hasHangul = tok.any { it in '\uAC00'..'\uD7A3' }
            val hasAsciiLetter = tok.any { it in 'A'..'Z' || it in 'a'..'z' }
            val hasWeirdSym = tok.any { it in "#<>]|[" }
            (hasWeirdSym && (hasHangul || hasAsciiLetter)) ||
                (hasHangul && tok.count { it in 'A'..'Z' } >= 1 && tok.length <= 4 && tok.any { it in "#<>)]" })
        }
        if (mixedGarbageTokens >= 2) return true
        if (tokens.size <= 3 && mixedGarbageTokens >= 1) return true
        return false
    }

    internal fun correctOcrEnglishTokens(ocrText: String, boxText: String): String {
        var fixed = ocrText
        // PDFBox 텍스트에 명확히 "AI"가 존재할 때 OCR의 대표 오인식(AL, AT, Al)을 AI로 교차 보정
        if (Regex("\\bAI\\b").containsMatchIn(boxText)) {
            fixed = fixed
                .replace(Regex("\\bAL\\b"), "AI")
                .replace(Regex("\\bAl\\b"), "AI")
                .replace(Regex("\\(AT\\)"), "(AI)")
                .replace(Regex("\\bAT(?=[가-힣\\s.,)])"), "AI")
        }
        return fixed
    }
}
