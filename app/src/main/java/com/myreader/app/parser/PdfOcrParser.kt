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
    ): ParsedDocument = withContext(Dispatchers.IO) {
        val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        val allPagesLines = mutableListOf<List<PdfLineInfo>>()

        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                val pageCount = renderer.pageCount
                for (pageIndex in 0 until pageCount) {
                    onProgress(pageIndex + 1, pageCount)
                    val pageLines = mutableListOf<PdfLineInfo>()
                    val bmp = renderer.openPage(pageIndex).use { page ->
                        val targetWidth = 1600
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
                    allPagesLines.add(PdfParser.mergeLineFragments(pageLines))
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
}
