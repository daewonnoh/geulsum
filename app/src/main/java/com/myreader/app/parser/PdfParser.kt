package com.myreader.app.parser

import com.myreader.app.model.CropMargins
import com.myreader.app.model.FootnoteRef
import com.myreader.app.model.ParsedDocument
import com.myreader.app.model.TextRect
import com.tom_roush.pdfbox.contentstream.PDFStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.DrawObject
import com.tom_roush.pdfbox.contentstream.operator.state.Concatenate
import com.tom_roush.pdfbox.contentstream.operator.state.Restore
import com.tom_roush.pdfbox.contentstream.operator.state.Save
import com.tom_roush.pdfbox.contentstream.operator.state.SetGraphicsStateParameters
import com.tom_roush.pdfbox.contentstream.operator.state.SetMatrix
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.InputStream
import java.text.Normalizer
import kotlin.math.abs

/**
 * PDFBox-Android를 사용하여 각 페이지의 줄 단위 텍스트, 바운딩 박스 좌표(0..1),
 * 폰트 크기 및 위첨자 각주 번호 위치를 추출한 뒤 PdfLayoutAnalyzer로 구조화합니다.
 */
object PdfParser {

    data class ParseResultWithQuality(
        val document: ParsedDocument,
        val pagesLines: List<List<PdfLineInfo>> = emptyList(),
        val pagesImageRects: List<List<TextRect>> = emptyList(),
        val totalGlyphs: Int,
        val corruptedGlyphs: Int,
        val rareUnicodeCount: Int = 0,
        val hasRiskyKoreanCmapFont: Boolean = false,
        val riskyLineCount: Int = 0
    ) {
        val needsOcrFallback: Boolean
            get() {
                val pages = document.pageCount.coerceAtLeast(1)
                val allText = document.paragraphs.joinToString(" ") { it.text }
                val totalChars = allText.length
                val avgCharsPerPage = totalChars.toFloat() / pages.toFloat()
                // 1. 스캔 PDF (텍스트 레이어가 거의 없음)
                if (avgCharsPerPage < 35f) return true
                // 2. 실제로 글리프가 손상된 줄이 1줄 이상 있으면 하이브리드 OCR 복원 (정상 줄은 유지)
                if (riskyLineCount >= 1) return true
                // 3. 폰트 ToUnicode CMap 손상 글리프 비율이 2.5% 이상
                if (totalGlyphs >= 30 && (corruptedGlyphs.toFloat() / totalGlyphs.toFloat()) >= 0.025f) return true
                // 4. 희귀 비한글/비라틴 깨진 유니코드 블록(Ⳓ, ᣪ, ጦ 등)이 3회 이상 출현
                if (rareUnicodeCount >= 3) return true
                // 5. 한컴 한글 특수 CMap 폰트 + 비정상 1글자 한글 끊김 과다
                if (hasRiskyKoreanCmapFont && hasExcessiveIsolatedHangul(allText)) return true
                return false
            }

        private fun hasExcessiveIsolatedHangul(text: String): Boolean {
            val tokens = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (tokens.size < 25) return false
            val hangulTokens = tokens.filter { tok -> tok.any { it in '\uAC00'..'\uD7A3' } }
            if (hangulTokens.size < 15) return false
            val singleHangul = hangulTokens.count { tok ->
                val clean = tok.trim('.', ',', '?', '!', ':', ';', '(', ')', '"', '\'', '“', '”', '‘', '’', '*', ')')
                clean.length == 1 && clean[0] in '\uAC00'..'\uD7A3'
            }
            return (singleHangul.toFloat() / hangulTokens.size.toFloat()) >= 0.12f
        }
    }

    fun parseWithQuality(
        file: File,
        documentId: String,
        title: String,
        cropMargins: CropMargins = CropMargins()
    ): ParseResultWithQuality {
        PDDocument.load(file).use { pdDoc ->
            return parseDocumentWithQuality(pdDoc, documentId, title, file.absolutePath, cropMargins)
        }
    }

    fun parse(
        file: File,
        documentId: String,
        title: String,
        cropMargins: CropMargins = CropMargins()
    ): ParsedDocument {
        return parseWithQuality(file, documentId, title, cropMargins).document
    }

    fun parse(
        inputStream: InputStream,
        documentId: String,
        title: String,
        localFilePath: String? = null,
        cropMargins: CropMargins = CropMargins()
    ): ParsedDocument {
        PDDocument.load(inputStream).use { pdDoc ->
            return parseDocumentWithQuality(pdDoc, documentId, title, localFilePath, cropMargins).document
        }
    }

    private fun parseDocumentWithQuality(
        pdDoc: PDDocument,
        documentId: String,
        title: String,
        localFilePath: String?,
        cropMargins: CropMargins
    ): ParseResultWithQuality {
        PdfToUnicodeCMapSanitizer.repairDocumentToUnicodeCMaps(pdDoc)
        val pageCount = pdDoc.numberOfPages
        val rawPagesLines = ArrayList<List<PdfLineInfo>>(pageCount)
        val allPagesImageRects = ArrayList<List<TextRect>>(pageCount)
        var totalGlyphs = 0
        var corruptedGlyphs = 0
        var rareUnicodeCount = 0
        var hasRiskyKoreanCmapFont = false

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
            totalGlyphs += collector.totalGlyphs
            corruptedGlyphs += collector.corruptedGlyphs
            rareUnicodeCount += collector.rareUnicodeCount
            if (collector.hasRiskyKoreanCmapFont) hasRiskyKoreanCmapFont = true
            rawPagesLines.add(collector.lines)

            val imgCollector = ImageRectCollector(pageIndex, pageWidth, pageHeight)
            runCatching { imgCollector.processPage(page) }
            allPagesImageRects.add(imgCollector.rects)
        }

        val docSplitX = PdfLayoutAnalyzer.detectDocumentSplitX(rawPagesLines)
        val allPagesLines = rawPagesLines.map { pageFragments ->
            val pageSplitX = PdfLayoutAnalyzer.detectPageGutter(pageFragments, docSplitX)?.splitX ?: docSplitX
            mergeLineFragments(pageFragments, pageSplitX)
        }

        val doc = PdfLayoutAnalyzer.analyze(
            pagesLines = allPagesLines,
            documentId = documentId,
            title = title,
            localFilePath = localFilePath,
            cropMargins = cropMargins
        )
        val riskyLineCount = allPagesLines.sumOf { page -> page.count { it.hasRiskyFont } }
        return ParseResultWithQuality(
            document = doc,
            pagesLines = allPagesLines,
            pagesImageRects = allPagesImageRects,
            totalGlyphs = totalGlyphs,
            corruptedGlyphs = corruptedGlyphs,
            rareUnicodeCount = rareUnicodeCount,
            hasRiskyKoreanCmapFont = hasRiskyKoreanCmapFont,
            riskyLineCount = riskyLineCount
        )
    }

    /**
     * PDFTextStripper.writeString()이 같은 줄을 폰트/자간 변화로 여러 조각(Fragment)으로
     * 쪼개 호출하는 경우를 방지하기 위해, 같은 Y 기준선의 조각들을 X좌표 순으로 한 줄로 병합합니다.
     * - 2단 논문의 수직 여백(splitX)을 가로지르는 조각은 절대로 병합하지 않아 좌·우 열이 합쳐지는 현상을 차단합니다.
     */
    internal fun mergeLineFragments(
        fragments: List<PdfLineInfo>,
        splitX: Float? = null
    ): List<PdfLineInfo> {
        if (fragments.size <= 1) return fragments
        val effectiveSplitX = splitX ?: PdfLayoutAnalyzer.detectPageGutter(fragments)?.splitX
        val maxMergeGap = if (effectiveSplitX != null) 0.045f else 0.055f

        val sorted = fragments.sortedWith(compareBy<PdfLineInfo> { (it.top + it.bottom) * 0.5f }.thenBy { it.left })
        val groups = mutableListOf<MutableList<PdfLineInfo>>()

        for (frag in sorted) {
            val fragMidY = (frag.top + frag.bottom) * 0.5f
            val fragH = (frag.bottom - frag.top).coerceAtLeast(0.010f)
            val targetGroup = groups.firstOrNull { g ->
                val ref = g.first()
                val refMidY = (ref.top + ref.bottom) * 0.5f
                val refH = (ref.bottom - ref.top).coerceAtLeast(0.010f)
                abs(fragMidY - refMidY) <= maxOf(refH, fragH) * 0.55f
            }
            if (targetGroup != null) {
                targetGroup.add(frag)
            } else {
                groups.add(mutableListOf(frag))
            }
        }

        val mergedLines = mutableListOf<PdfLineInfo>()
        for (group in groups) {
            group.sortBy { it.left }
            var cur = group[0]
            for (i in 1 until group.size) {
                val next = group[i]
                val gap = next.left - cur.right
                val crossesColumnGutter = effectiveSplitX != null &&
                    cur.right <= effectiveSplitX + 0.012f &&
                    next.left >= effectiveSplitX - 0.012f &&
                    gap >= 0.012f
                // 2단 열 경계를 넘지 않고 수평 간격이 좁은 조각만 같은 열의 한 줄로 병합
                if (!crossesColumnGutter && gap < maxMergeGap) {
                    val needSpace = gap > 0.004f && !cur.text.endsWith(" ") && !next.text.startsWith(" ")
                    val sep = if (needSpace) " " else ""
                    val baseOffset = cur.text.length + sep.length
                    val combinedText = cur.text + sep + next.text
                    val combinedCharRects = ArrayList<TextRect?>(combinedText.length).apply {
                        addAll(cur.charRects)
                        if (needSpace) add(null)
                        addAll(next.charRects)
                    }
                    val combinedRefs = cur.superscriptRefs + next.superscriptRefs.map {
                        it.copy(charOffset = baseOffset + it.charOffset)
                    }
                    cur = PdfLineInfo(
                        pageIndex = cur.pageIndex,
                        text = combinedText,
                        left = minOf(cur.left, next.left),
                        top = minOf(cur.top, next.top),
                        right = maxOf(cur.right, next.right),
                        bottom = maxOf(cur.bottom, next.bottom),
                        fontSize = if (cur.text.length >= next.text.length) cur.fontSize else next.fontSize,
                        superscriptRefs = combinedRefs,
                        charRects = combinedCharRects,
                        hasRiskyFont = cur.hasRiskyFont || next.hasRiskyFont
                    )
                } else {
                    mergedLines.add(cur)
                    cur = next
                }
            }
            mergedLines.add(cur)
        }
        return mergedLines
    }

    /**
     * 같은 Y 기준선에 정렬된 글리프 좌표 배열에서 수평 간격(열 여백)이 splitThresholdNorm 이상인
     * 지점을 찾아 독립된 세그먼트 인덱스 범위들로 분리합니다.
     */
    internal fun splitIndexRangesByHorizontalGap(
        starts: FloatArray,
        ends: FloatArray,
        isBlank: BooleanArray,
        pageWidth: Float,
        splitThresholdNorm: Float
    ): List<IntRange> {
        val result = mutableListOf<IntRange>()
        var segStart = 0
        var segHasNonBlank = false
        var lastNonBlankEndX = Float.NaN
        val safePageW = pageWidth.coerceAtLeast(1f)

        for (i in starts.indices) {
            val blank = isBlank[i]
            if (!blank && !lastNonBlankEndX.isNaN()) {
                val gapNorm = (starts[i] - lastNonBlankEndX) / safePageW
                if (gapNorm >= splitThresholdNorm && segHasNonBlank) {
                    result.add(segStart until i)
                    segStart = i
                    segHasNonBlank = false
                }
            }
            if (!blank) {
                segHasNonBlank = true
                lastNonBlankEndX = if (lastNonBlankEndX.isNaN()) ends[i] else maxOf(lastNonBlankEndX, ends[i])
            }
        }
        if (segHasNonBlank && segStart < starts.size) {
            result.add(segStart until starts.size)
        }
        return result
    }

    private class CoordinateLineStripper(
        private val pageIndex: Int,
        private val pageWidth: Float,
        private val pageHeight: Float
    ) : PDFTextStripper() {

        val lines = mutableListOf<PdfLineInfo>()
        var totalGlyphs = 0
        var corruptedGlyphs = 0
        var rareUnicodeCount = 0
        var hasRiskyKoreanCmapFont = false

        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
            if (textPositions.isNullOrEmpty()) return

            // PDFTextStripper(sortByPosition=true)가 2단 논문의 좌·우 열을 한 줄로 합쳐 넘기는 경우를 방지하기 위해
            // 인접 비공백 글리프 사이에 큰 수평 간격(열 여백)이 있으면 독립된 세그먼트로 분리합니다.
            val nonBlankPositions = textPositions.filter { !it.unicode.isNullOrBlank() }
            if (nonBlankPositions.isEmpty()) return

            val allFontSizes = nonBlankPositions.map { it.fontSizeInPt }.filter { it > 0f }.sorted()
            val rowMedianFont = if (allFontSizes.isNotEmpty()) allFontSizes[allFontSizes.size / 2] else 10f
            val fontNorm = (rowMedianFont / pageWidth).coerceIn(0.008f, 0.04f)
            val splitThreshold = (fontNorm * 1.15f).coerceIn(0.014f, 0.022f)

            val sortedPositions = textPositions.sortedBy { it.xDirAdj }
            val segments = splitPositionsByHorizontalGap(sortedPositions, splitThreshold)
            if (segments.size <= 1) {
                emitLineFromPositions(text, textPositions)
            } else {
                for (seg in segments) {
                    emitLineFromPositions(explicitText = null, textPositions = seg)
                }
            }
        }

        private fun splitPositionsByHorizontalGap(
            positions: List<TextPosition>,
            splitThresholdNorm: Float
        ): List<List<TextPosition>> {
            val n = positions.size
            val starts = FloatArray(n) { positions[it].xDirAdj }
            val ends = FloatArray(n) { positions[it].xDirAdj + positions[it].widthDirAdj }
            val blanks = BooleanArray(n) { positions[it].unicode.isNullOrBlank() }
            val ranges = splitIndexRangesByHorizontalGap(starts, ends, blanks, pageWidth, splitThresholdNorm)
            return ranges.map { r -> positions.subList(r.first, r.last + 1) }
        }

        private fun emitLineFromPositions(
            explicitText: String?,
            textPositions: List<TextPosition>
        ) {
            if (textPositions.isEmpty()) return
            var lineSevereBad = 0
            var linePuaCount = 0
            var lineNonSpace = 0
            for (tp in textPositions) {
                totalGlyphs++
                val fontName = runCatching { tp.font?.name.orEmpty() }.getOrDefault("")
                if (fontName.startsWith("*") ||
                    fontName.contains("+*") ||
                    fontName.contains("RKSJ", ignoreCase = true) ||
                    fontName.contains("KSCms-UHC", ignoreCase = true)
                ) {
                    // 폰트 이름만으로 바로 hasRiskyFont를 켜지 않고, 실제 깨짐 통계 보조용으로만 기록
                    hasRiskyKoreanCmapFont = true
                }
                val u = tp.unicode
                if (!u.isNullOrBlank()) {
                    lineNonSpace += u.length
                }
                when {
                    u.isNullOrEmpty() || u.any { it == '\uFFFD' || it.code < 0x20 } -> {
                        corruptedGlyphs++
                        lineSevereBad++
                    }
                    u.any { isRareCorruptedScript(it) } -> {
                        rareUnicodeCount++
                        corruptedGlyphs++
                        lineSevereBad++
                    }
                    u.any { it in '\uE000'..'\uF8FF' } -> {
                        // 머리글 구분자 같은 장식용 PUA 1~2자는 정상 줄로 유지 (과다할 때만 손상 판정)
                        linePuaCount++
                    }
                }
            }
            val lineHasRiskyFont = isLineActuallyCorrupted(
                severeBadCount = lineSevereBad,
                puaCount = linePuaCount,
                nonSpaceLen = lineNonSpace
            )

            val validPositions = textPositions.filter { !it.unicode.isNullOrBlank() }
            if (validPositions.isEmpty()) return

            val assembledText = explicitText ?: assembleTextFromPositions(textPositions)
            val normalizedRaw = Normalizer.normalize(assembledText, Normalizer.Form.NFC).trim()
            val raw = normalizedRaw
                .replace(Regex("[\\uE000-\\uF8FF]"), " ")
                .replace(Regex("[\\u0000-\\u001F\\uFFFD]"), "")
                .replace(Regex("\\s{2,}"), " ")
                .trim()
            if (raw.isEmpty()) return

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

            val charRects = buildCharRectsFromPositions(textPositions)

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
                    charRects = charRects,
                    hasRiskyFont = lineHasRiskyFont
                )
            )
        }

        private fun assembleTextFromPositions(positions: List<TextPosition>): String {
            val sb = StringBuilder()
            var prevEndX = Float.NaN
            var prevSpaceW = 0f
            var prevLastChar: Char? = null

            for (tp in positions) {
                val u = tp.unicode ?: continue
                if (u.isEmpty()) continue
                val isBlank = u.isBlank()
                if (!isBlank && !prevEndX.isNaN() && sb.isNotEmpty() && !sb.last().isWhitespace()) {
                    val gap = tp.xDirAdj - prevEndX
                    val spaceW = tp.widthOfSpace.takeIf { it > 0.5f }
                        ?: prevSpaceW.takeIf { it > 0.5f }
                        ?: (tp.fontSizeInPt * 0.25f)
                    val firstCh = u.first()
                    val bothHangul = prevLastChar != null &&
                        prevLastChar in '\uAC00'..'\uD7A3' &&
                        firstCh in '\uAC00'..'\uD7A3'
                    val spaceFactor = if (bothHangul) 0.58f else 0.42f
                    if (gap > maxOf(spaceW * spaceFactor, tp.fontSizeInPt * 0.13f)) {
                        sb.append(' ')
                    }
                }
                sb.append(if (isBlank) " " else u)
                if (!isBlank) {
                    val endX = tp.xDirAdj + tp.widthDirAdj
                    prevEndX = if (prevEndX.isNaN()) endX else maxOf(prevEndX, endX)
                    prevSpaceW = tp.widthOfSpace.takeIf { it > 0.5f } ?: prevSpaceW
                    prevLastChar = u.last()
                }
            }
            return sb.toString()
        }

        private fun buildCharRectsFromPositions(positions: List<TextPosition>): List<TextRect?> {
            val fullRects = ArrayList<TextRect?>()
            val fullText = StringBuilder()
            var prevEndX = Float.NaN
            var prevSpaceW = 0f
            var prevLastChar: Char? = null

            for (tp in positions) {
                val u = tp.unicode ?: continue
                if (u.isEmpty()) continue
                val isBlank = u.isBlank()
                if (!isBlank && !prevEndX.isNaN() && fullText.isNotEmpty() && !fullText.last().isWhitespace()) {
                    val gap = tp.xDirAdj - prevEndX
                    val spaceW = tp.widthOfSpace.takeIf { it > 0.5f }
                        ?: prevSpaceW.takeIf { it > 0.5f }
                        ?: (tp.fontSizeInPt * 0.25f)
                    val firstCh = u.first()
                    val bothHangul = prevLastChar != null &&
                        prevLastChar in '\uAC00'..'\uD7A3' &&
                        firstCh in '\uAC00'..'\uD7A3'
                    val spaceFactor = if (bothHangul) 0.58f else 0.42f
                    if (gap > maxOf(spaceW * spaceFactor, tp.fontSizeInPt * 0.13f)) {
                        fullText.append(' ')
                        fullRects.add(null)
                    }
                }
                val tpRect = if (isBlank) {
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
                if (!isBlank) {
                    val endX = tp.xDirAdj + tp.widthDirAdj
                    prevEndX = if (prevEndX.isNaN()) endX else maxOf(prevEndX, endX)
                    prevSpaceW = tp.widthOfSpace.takeIf { it > 0.5f } ?: prevSpaceW
                    prevLastChar = u.last()
                }
            }
            val fullStr = fullText.toString()
            val firstNonWs = fullStr.indexOfFirst { !it.isWhitespace() }
            val lastNonWs = fullStr.indexOfLast { !it.isWhitespace() }
            val charRects = ArrayList<TextRect?>()
            if (firstNonWs >= 0 && lastNonWs >= firstNonWs) {
                var prevWs = false
                for (idx in firstNonWs..lastNonWs) {
                    val ch = fullStr[idx]
                    if (ch.isWhitespace()) {
                        if (!prevWs) {
                            charRects.add(null)
                            prevWs = true
                        }
                    } else {
                        charRects.add(fullRects[idx])
                        prevWs = false
                    }
                }
            }
            return charRects
        }

        private fun isRareCorruptedScript(ch: Char): Boolean {
            val code = ch.code
            // 콥트, 에티오피아, 캐나다 원주민 음절, 타이, 티베트, 확장 그리스/발음기호 등 깨진 CMap 블록
            // (0x2E80..0x2FDF는 정상 학술 논문의 한자 강희부수 ⾦·⺠·⽑ 등이 포함되므로 제외)
            return code in 0x1200..0x19FF ||
                code in 0x1D00..0x1FFF ||
                code in 0x2C80..0x2CFF
        }
    }

    internal fun isLineActuallyCorrupted(
        severeBadCount: Int,
        puaCount: Int,
        nonSpaceLen: Int
    ): Boolean {
        val safeLen = nonSpaceLen.coerceAtLeast(1).toFloat()
        if (severeBadCount >= 2) return true
        if (severeBadCount >= 1 && (severeBadCount.toFloat() / safeLen) >= 0.15f) return true
        if (puaCount >= 3 && (puaCount.toFloat() / safeLen) >= 0.25f) return true
        return false
    }

    /**
     * 페이지 내 삽입된 래스터 이미지(PDImageXObject)의 정규화 바운딩 박스(0..1, top-down)를 수집합니다.
     * 하이브리드 OCR에서 신문 기사/도표 이미지 내부 텍스트가 본문으로 유입되는 것을 차단할 때 사용됩니다.
     */
    private class ImageRectCollector(
        private val pageIndex: Int,
        private val pageWidth: Float,
        private val pageHeight: Float
    ) : PDFStreamEngine() {
        val rects = mutableListOf<TextRect>()

        init {
            addOperator(Concatenate())
            addOperator(DrawObject())
            addOperator(SetGraphicsStateParameters())
            addOperator(Save())
            addOperator(Restore())
            addOperator(SetMatrix())
        }

        override fun processOperator(
            operator: com.tom_roush.pdfbox.contentstream.operator.Operator,
            operands: MutableList<com.tom_roush.pdfbox.cos.COSBase>
        ) {
            if (operator.name == "Do" && operands.size == 1) {
                val objName = operands[0] as? COSName
                if (objName != null) {
                    val xobj = runCatching { resources?.getXObject(objName) }.getOrNull()
                    if (xobj is PDImageXObject) {
                        val ctm = graphicsState.currentTransformationMatrix
                        val x0 = ctm.translateX
                        val w = kotlin.math.abs(ctm.scalingFactorX)
                        val h = kotlin.math.abs(ctm.scalingFactorY)
                        val yBottom = ctm.translateY
                        val yTop = yBottom + h

                        val left = (x0 / pageWidth).coerceIn(0f, 1f)
                        val right = ((x0 + w) / pageWidth).coerceIn(0f, 1f)
                        val top = ((pageHeight - yTop) / pageHeight).coerceIn(0f, 1f)
                        val bottom = ((pageHeight - yBottom) / pageHeight).coerceIn(0f, 1f)
                        if (right - left >= 0.05f && bottom - top >= 0.03f) {
                            rects.add(TextRect(pageIndex, left, top, right, bottom))
                        }
                        return
                    }
                }
            }
            super.processOperator(operator, operands)
        }
    }
}
