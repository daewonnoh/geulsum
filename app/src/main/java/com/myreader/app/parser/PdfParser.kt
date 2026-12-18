package com.myreader.app.parser

import com.myreader.app.model.CropMargins
import com.myreader.app.model.FootnoteRef
import com.myreader.app.model.ParsedDocument
import com.myreader.app.model.TextRect
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.InputStream

/**
 * PDFBox-Android를 사용하여 각 페이지의 줄 단위 텍스트, 바운딩 박스 좌표(0..1),
 * 폰트 크기 및 위첨자 각주 번호 위치를 추출한 뒤 PdfLayoutAnalyzer로 구조화합니다.
 */
object PdfParser {

    fun parse(
        file: File,
        documentId: String,
        title: String,
        cropMargins: CropMargins = CropMargins()
    ): ParsedDocument {
        PDDocument.load(file).use { pdDoc ->
            return parseDocument(pdDoc, documentId, title, file.absolutePath, cropMargins)
        }
    }

    fun parse(
        inputStream: InputStream,
        documentId: String,
        title: String,
        localFilePath: String? = null,
        cropMargins: CropMargins = CropMargins()
    ): ParsedDocument {
        PDDocument.load(inputStream).use { pdDoc ->
            return parseDocument(pdDoc, documentId, title, localFilePath, cropMargins)
        }
    }

    private fun parseDocument(
        pdDoc: PDDocument,
        documentId: String,
        title: String,
        localFilePath: String?,
        cropMargins: CropMargins
    ): ParsedDocument {
        val pageCount = pdDoc.numberOfPages
        val allPagesLines = ArrayList<List<PdfLineInfo>>(pageCount)

        for (pageIndex in 0 until pageCount) {
            val page = pdDoc.getPage(pageIndex)
            val mediaBox = page.cropBox ?: page.mediaBox
            val pageWidth = mediaBox.width.coerceAtLeast(1f)
            val pageHeight = mediaBox.height.coerceAtLeast(1f)

            val collector = CoordinateLineStripper(pageIndex, pageWidth, pageHeight).apply {
                sortByPosition = true
                startPage = pageIndex + 1
                endPage = pageIndex + 1
            }
            collector.getText(pdDoc)
            allPagesLines.add(collector.lines)
        }

        return PdfLayoutAnalyzer.analyze(
            pagesLines = allPagesLines,
            documentId = documentId,
            title = title,
            localFilePath = localFilePath,
            cropMargins = cropMargins
        )
    }

    private class CoordinateLineStripper(
        private val pageIndex: Int,
        private val pageWidth: Float,
        private val pageHeight: Float
    ) : PDFTextStripper() {

        val lines = mutableListOf<PdfLineInfo>()

        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
            val raw = text?.trim() ?: return
            if (raw.isEmpty() || textPositions.isNullOrEmpty()) return

            val validPositions = textPositions.filter { !it.unicode.isNullOrBlank() }
            if (validPositions.isEmpty()) return

            val left = (validPositions.minOf { it.xDirAdj } / pageWidth).coerceIn(0f, 1f)
            val right = (validPositions.maxOf { it.xDirAdj + it.widthDirAdj } / pageWidth).coerceIn(0f, 1f)
            val top = (validPositions.minOf { it.yDirAdj - it.heightDir } / pageHeight).coerceIn(0f, 1f)
            val bottom = (validPositions.maxOf { it.yDirAdj } / pageHeight).coerceIn(0f, 1f)

            val fontSizes = validPositions.map { it.fontSizeInPt }.filter { it > 0f }.sorted()
            val medianFont = if (fontSizes.isNotEmpty()) fontSizes[fontSizes.size / 2] else 10f
            val baselines = validPositions.map { it.yDirAdj }.sorted()
            val medianBaseline = baselines[baselines.size / 2]

            // 위첨자 숫자(각주 번호) 감지: 본문보다 작은 폰트 + 기준선보다 위로 올라간 숫자
            val superscriptRefs = mutableListOf<FootnoteRef>()
            val numBuf = StringBuilder()
            var numStartOffset = -1
            var charCursor = 0

            for (tp in textPositions) {
                val u = tp.unicode ?: ""
                val isSupChar = tp.fontSizeInPt > 0f &&
                    tp.fontSizeInPt < medianFont * 0.80f &&
                    (medianBaseline - tp.yDirAdj) > medianFont * 0.18f &&
                    u.all { it.isDigit() || it == ')' }

                if (isSupChar && u.isNotEmpty()) {
                    if (numBuf.isEmpty()) numStartOffset = charCursor
                    numBuf.append(u.filter { it.isDigit() })
                } else {
                    if (numBuf.isNotEmpty()) {
                        val numStr = numBuf.toString()
                        if (numStr.length in 1..3) {
                            superscriptRefs.add(FootnoteRef(numStr, numStartOffset))
                        }
                        numBuf.clear()
                    }
                }
                charCursor += u.length
            }
            if (numBuf.isNotEmpty()) {
                val numStr = numBuf.toString()
                if (numStr.length in 1..3) {
                    superscriptRefs.add(FootnoteRef(numStr, numStartOffset))
                }
            }

            val charRects = ArrayList<TextRect?>(raw.length)
            val fullRects = ArrayList<TextRect?>()
            val fullText = StringBuilder()
            for (tp in textPositions) {
                val u = tp.unicode ?: continue
                if (u.isEmpty()) continue
                val tpRect = if (u.isBlank()) {
                    null
                } else {
                    TextRect(
                        pageIndex = pageIndex,
                        left = (tp.xDirAdj / pageWidth).coerceIn(0f, 1f),
                        top = ((tp.yDirAdj - tp.heightDir) / pageHeight).coerceIn(0f, 1f),
                        right = ((tp.xDirAdj + tp.widthDirAdj) / pageWidth).coerceIn(0f, 1f),
                        bottom = (tp.yDirAdj / pageHeight).coerceIn(0f, 1f)
                    )
                }
                for (ch in u) {
                    fullText.append(ch)
                    fullRects.add(tpRect)
                }
            }
            val fullStr = fullText.toString()
            val firstNonWs = fullStr.indexOfFirst { !it.isWhitespace() }
            val lastNonWs = fullStr.indexOfLast { !it.isWhitespace() }
            if (firstNonWs >= 0 && lastNonWs >= firstNonWs) {
                for (idx in firstNonWs..lastNonWs) {
                    charRects.add(fullRects[idx])
                }
            }

            lines.add(
                PdfLineInfo(
                    pageIndex = pageIndex,
                    text = raw,
                    left = left,
                    top = top,
                    right = right,
                    bottom = bottom,
                    fontSize = medianFont,
                    superscriptRefs = superscriptRefs,
                    charRects = charRects
                )
            )
        }
    }
}
