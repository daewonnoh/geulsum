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
        cropMargins: CropMargins = CropMargins(),
        onProgress: (currentPage: Int, totalPages: Int) -> Unit = { _, _ -> }
    ): ParsedDocument = withContext(Dispatchers.IO) {
        val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        val allPagesLines = mutableListOf<List<PdfLineInfo>>()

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
                                    val sb = StringBuilder()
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
                                        if (sb.isNotEmpty()) {
                                            sb.append(' ')
                                            charRects.add(null)
                                        }
                                        sb.append(elText)
                                        for (ch in elText) {
                                            charRects.add(if (ch.isWhitespace()) null else elRect)
                                        }
                                    }
                                    val assembled = sb.toString().trim()
                                    if (assembled.isNotEmpty()) {
                                        pageLines.add(
                                            PdfLineInfo(
                                                pageIndex = pageIndex,
                                                text = assembled,
                                                left = l,
                                                top = t,
                                                right = r,
                                                bottom = b,
                                                fontSize = estFontSize,
                                                charRects = charRects
                                            )
                                        )
                                    }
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
                    val mergedOcrLines = PdfParser.mergeLineFragments(pageLines)
                    if (boxLines != null && boxLines.isNotEmpty() && pageCharCount >= 35) {
                        allPagesLines.add(mergeBoxAndOcrLines(boxLines, mergedOcrLines))
                    } else {
                        allPagesLines.add(mergedOcrLines)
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
        ocrLines: List<PdfLineInfo>
    ): List<PdfLineInfo> {
        if (ocrLines.isEmpty()) return boxLines
        val result = mutableListOf<PdfLineInfo>()
        val usedOcr = BooleanArray(ocrLines.size)

        for (bLine in boxLines) {
            if (!bLine.hasRiskyFont) {
                result.add(bLine)
                // 대응하는 OCR 줄은 사용 처리
                val bMid = (bLine.top + bLine.bottom) * 0.5f
                val bH = (bLine.bottom - bLine.top).coerceAtLeast(0.012f)
                ocrLines.forEachIndexed { idx, oLine ->
                    val oMid = (oLine.top + oLine.bottom) * 0.5f
                    if (kotlin.math.abs(bMid - oMid) <= bH * 0.85f) {
                        usedOcr[idx] = true
                    }
                }
            } else {
                val bMid = (bLine.top + bLine.bottom) * 0.5f
                val bH = (bLine.bottom - bLine.top).coerceAtLeast(0.012f)
                val matchedIdx = ocrLines.indices.firstOrNull { idx ->
                    !usedOcr[idx] && kotlin.math.abs(((ocrLines[idx].top + ocrLines[idx].bottom) * 0.5f) - bMid) <= bH * 1.1f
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
        // PDFBox에서 완전히 누락된 줄(예: 제목이 아예 디코딩 안 된 경우)은 OCR에서 추가
        ocrLines.forEachIndexed { idx, oLine ->
            if (!usedOcr[idx] && oLine.text.isNotBlank()) {
                result.add(oLine)
            }
        }
        return result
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
