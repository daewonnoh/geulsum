package com.myreader.app.parser

import com.myreader.app.model.DocumentFormat
import com.myreader.app.model.FootnoteItem
import com.myreader.app.model.FootnoteRef
import com.myreader.app.model.ParagraphBlock
import com.myreader.app.model.ParsedDocument
import com.myreader.app.model.TextRect
import com.myreader.app.model.TocEntry
import kotlin.math.abs

/**
 * PDF 한 줄의 추출 데이터 (정규화된 페이지 좌표 0f..1f).
 */
data class PdfLineInfo(
    val pageIndex: Int,
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val fontSize: Float,
    val superscriptRefs: List<FootnoteRef> = emptyList(),
    val charRects: List<TextRect?> = emptyList()
)

/**
 * 순수 Kotlin PDF 레이아웃 분석기 (JVM 단위 테스트 가능).
 * - 상단 머리글·하단 쪽번호 자동 필터링
 * - 하단 각주 영역 감지 및 다중 줄 각주 병합
 * - 1단 / 2단 학술 논문 열 분리 및 읽기 순서 재정렬
 * - 문단 병합, 목차(섹션) 추출, 참고문헌 경계 감지, 본문-각주 자동 매칭
 */
object PdfLayoutAnalyzer {

    private val pageNumberRegex = Regex("^\\s*[-–—]?\\s*(?:page\\s*)?\\d{1,4}\\s*[-–—]?\\s*$", RegexOption.IGNORE_CASE)
    private val footnoteStartRegex = Regex("^\\s*(?:\\[(\\d{1,3})\\]|(\\d{1,3})\\)|(\\d{1,3})\\.(?=\\s)|([¹²³⁴⁵⁶⁷⁸⁹⁰]+)|(\\*\\*|\\*|†))\\s*(.+)$")

    private val superscriptMap = mapOf(
        '¹' to '1', '²' to '2', '³' to '3', '⁴' to '4', '⁵' to '5',
        '⁶' to '6', '⁷' to '7', '⁸' to '8', '⁹' to '9', '⁰' to '0'
    )

    fun analyze(
        pagesLines: List<List<PdfLineInfo>>,
        documentId: String,
        title: String,
        localFilePath: String? = null,
        cropMargins: com.myreader.app.model.CropMargins = com.myreader.app.model.CropMargins()
    ): ParsedDocument {
        val allFontSizes = pagesLines.flatten()
            .filter { it.text.length >= 12 && it.fontSize > 0f }
            .map { it.fontSize }
            .sorted()
        val bodyFontSize = if (allFontSizes.isNotEmpty()) {
            allFontSizes[allFontSizes.size / 2]
        } else {
            10f
        }

        val paragraphs = mutableListOf<ParagraphBlock>()
        val footnotes = linkedMapOf<String, FootnoteItem>()
        val toc = mutableListOf<TocEntry>()
        var inReferenceSection = false

        pagesLines.forEachIndexed { pageIndex, rawLines ->
            if (rawLines.isEmpty()) return@forEachIndexed

            // 1. 사용자 지정 여백 크롭 + 상단 머리글 / 하단 쪽번호 제거
            val filtered = rawLines.filterNot { line ->
                val t = line.text.trim()
                val centerX = (line.left + line.right) * 0.5f
                val centerY = (line.top + line.bottom) * 0.5f
                val outsideCrop = centerX < cropMargins.left || centerX > cropMargins.right ||
                    centerY < cropMargins.top || centerY > cropMargins.bottom
                if (outsideCrop) true
                else if (t.isEmpty()) true
                else if (line.bottom > 0.91f && (pageNumberRegex.matches(t) || t.length <= 6)) true
                else if (line.top < 0.065f && t.length <= 55 && line.fontSize <= bodyFontSize * 0.95f) true
                else false
            }

            // 2. 페이지 하단 각주 영역 분리
            val (bodyLinesRaw, pageFootnotes) = extractFootnotes(filtered, bodyFontSize, pageIndex)
            for ((num, item) in pageFootnotes) {
                if (!footnotes.containsKey(num)) {
                    footnotes[num] = item
                } else {
                    // 동일 번호가 다른 페이지에 있으면 페이지 접두사로 충돌 방지 가능하지만, 우선 첫 항목 유지 또는 이어붙임
                    val existing = footnotes[num]!!
                    if (existing.pageIndex == pageIndex) {
                        footnotes[num] = existing.copy(
                            text = "${existing.text} ${item.text}".trim(),
                            rects = existing.rects + item.rects
                        )
                    } else {
                        footnotes["${pageIndex + 1}-$num"] = item.copy(number = "${pageIndex + 1}-$num")
                    }
                }
            }

            // 3. 1단 / 2단 읽기 순서 정렬
            val orderedBodyLines = orderColumns(bodyLinesRaw)

            // 4. 문단 병합 및 본문 각주 참조 매칭
            val pageParagraphs = mergeIntoParagraphs(
                lines = orderedBodyLines,
                bodyFontSize = bodyFontSize,
                pageFootnoteNumbers = pageFootnotes.keys,
                startIndex = paragraphs.size,
                inReferenceSectionInitial = inReferenceSection
            )

            for (para in pageParagraphs) {
                if (para.isReferenceSection) inReferenceSection = true
                paragraphs.add(para)
                if (para.isHeading) {
                    toc.add(
                        TocEntry(
                            title = para.text.take(80),
                            level = para.headingLevel,
                            paragraphIndex = para.index,
                            pageIndex = para.pageIndex
                        )
                    )
                }
            }
        }

        return ParsedDocument(
            id = documentId,
            title = title,
            format = DocumentFormat.PDF,
            localFilePath = localFilePath,
            paragraphs = paragraphs,
            footnotes = footnotes,
            toc = toc,
            pageCount = pagesLines.size.coerceAtLeast(1)
        )
    }

    private fun extractFootnotes(
        lines: List<PdfLineInfo>,
        bodyFontSize: Float,
        pageIndex: Int
    ): Pair<List<PdfLineInfo>, LinkedHashMap<String, FootnoteItem>> {
        val sortedByY = lines.sortedWith(compareBy<PdfLineInfo> { it.top }.thenBy { it.left })
        val footnoteLineIndices = mutableSetOf<Int>()
        val pageFootnotes = linkedMapOf<String, FootnoteItem>()

        var currentFnNum: String? = null
        val fnTextBuilders = linkedMapOf<String, StringBuilder>()
        val fnRects = linkedMapOf<String, MutableList<TextRect>>()

        for (i in sortedByY.indices) {
            val line = sortedByY[i]
            val isBottomZone = line.top >= 0.65f
            val isSmallerFont = line.fontSize > 0f && line.fontSize <= bodyFontSize * 0.92f
            val match = footnoteStartRegex.matchEntire(line.text.trim())

            if (isBottomZone && match != null && (isSmallerFont || line.top >= 0.72f)) {
                val rawNum = match.groupValues[1].ifEmpty {
                    match.groupValues[2].ifEmpty {
                        match.groupValues[3].ifEmpty {
                            match.groupValues[4].takeIf { it.isNotEmpty() }?.let { normalizeSuperscript(it) }
                                ?: match.groupValues[5]
                        }
                    }
                }
                val content = match.groupValues[6].trim()
                if (rawNum.isNotEmpty() && content.isNotEmpty()) {
                    currentFnNum = rawNum
                    footnoteLineIndices.add(i)
                    fnTextBuilders.getOrPut(rawNum) { StringBuilder() }.apply {
                        if (isNotEmpty()) append(' ')
                        append(content)
                    }
                    fnRects.getOrPut(rawNum) { mutableListOf() }.add(
                        TextRect(pageIndex, line.left, line.top, line.right, line.bottom)
                    )
                    continue
                }
            }

            // 이미 각주 영역에 들어왔고 바로 이어지는 작은 글씨 줄이면 현재 각주에 병합
            if (currentFnNum != null && isBottomZone && isSmallerFont) {
                footnoteLineIndices.add(i)
                fnTextBuilders[currentFnNum]?.apply {
                    if (isNotEmpty()) append(' ')
                    append(line.text.trim())
                }
                fnRects[currentFnNum]?.add(
                    TextRect(pageIndex, line.left, line.top, line.right, line.bottom)
                )
            } else if (currentFnNum != null && !isBottomZone) {
                currentFnNum = null
            }
        }

        for ((num, sb) in fnTextBuilders) {
            pageFootnotes[num] = FootnoteItem(
                number = num,
                text = sb.toString().replace(Regex("\\s+"), " ").trim(),
                pageIndex = pageIndex,
                rects = fnRects[num].orEmpty()
            )
        }

        val bodyLines = sortedByY.filterIndexed { idx, _ -> idx !in footnoteLineIndices }
        return bodyLines to pageFootnotes
    }

    internal fun orderColumns(lines: List<PdfLineInfo>): List<PdfLineInfo> {
        if (lines.size < 6) {
            return lines.sortedWith(compareBy<PdfLineInfo> { it.top }.thenBy { it.left })
        }

        val leftCol = mutableListOf<PdfLineInfo>()
        val rightCol = mutableListOf<PdfLineInfo>()
        val fullWidth = mutableListOf<PdfLineInfo>()

        for (line in lines) {
            when {
                line.right <= 0.525f -> leftCol.add(line)
                line.left >= 0.475f -> rightCol.add(line)
                else -> fullWidth.add(line)
            }
        }

        // 실제 2단 논문인지 검증: 같은 Y 높이에 좌열과 우열이 나란히 쌍으로 존재하는 줄이 3쌍 이상이어야 함
        val pairedRows = leftCol.count { l ->
            val lMid = (l.top + l.bottom) * 0.5f
            val lH = (l.bottom - l.top).coerceAtLeast(0.012f)
            rightCol.any { r ->
                val rMid = (r.top + r.bottom) * 0.5f
                abs(lMid - rMid) <= lH * 1.2f && (r.left - l.right) >= 0.02f
            }
        }

        val isTwoColumn = leftCol.size >= 3 && rightCol.size >= 3 &&
            pairedRows >= 3 &&
            (leftCol.size + rightCol.size) >= (lines.size * 0.55f)

        if (!isTwoColumn) {
            return lines.sortedWith(compareBy<PdfLineInfo> { it.top }.thenBy { it.left })
        }

        val minColTop = minOf(
            leftCol.minOf { it.top },
            rightCol.minOf { it.top }
        )
        val topFull = fullWidth.filter { it.bottom <= minColTop + 0.02f }.sortedBy { it.top }
        val bottomFull = fullWidth.filter { it.bottom > minColTop + 0.02f }.sortedBy { it.top }

        return buildList {
            addAll(topFull)
            addAll(leftCol.sortedBy { it.top })
            addAll(rightCol.sortedBy { it.top })
            addAll(bottomFull)
        }
    }

    private fun mergeIntoParagraphs(
        lines: List<PdfLineInfo>,
        bodyFontSize: Float,
        pageFootnoteNumbers: Set<String>,
        startIndex: Int,
        inReferenceSectionInitial: Boolean
    ): List<ParagraphBlock> {
        if (lines.isEmpty()) return emptyList()

        val result = mutableListOf<ParagraphBlock>()
        var inRef = inReferenceSectionInitial

        val currentText = StringBuilder()
        val currentRects = mutableListOf<TextRect>()
        val currentCharRects = mutableListOf<TextRect?>()
        val currentRefs = mutableListOf<FootnoteRef>()
        var currentIsHeading = false
        var currentHeadingLevel = 0
        var prevLine: PdfLineInfo? = null

        fun flush() {
            // 단일 패스로 공백 정규화 및 trim을 수행해 text와 charRects 인덱스 1:1 일치 보장
            val normText = StringBuilder(currentText.length)
            val normCharRects = ArrayList<TextRect?>(currentCharRects.size)
            var prevSpace = true
            for (idx in 0 until currentText.length) {
                val ch = currentText[idx]
                val rect = currentCharRects.getOrNull(idx)
                if (ch.isWhitespace()) {
                    if (!prevSpace) {
                        normText.append(' ')
                        normCharRects.add(null)
                        prevSpace = true
                    }
                } else {
                    normText.append(ch)
                    normCharRects.add(rect)
                    prevSpace = false
                }
            }
            if (normText.isNotEmpty() && normText.last() == ' ') {
                normText.deleteCharAt(normText.length - 1)
                if (normCharRects.isNotEmpty()) normCharRects.removeAt(normCharRects.size - 1)
            }

            val text = normText.toString()
            if (text.isNotEmpty()) {
                val detectedLevel = if (currentHeadingLevel > 0) {
                    currentHeadingLevel
                } else {
                    HeadingDetector.detectHeadingLevel(text)
                }
                val isHeading = currentIsHeading || detectedLevel > 0
                if (HeadingDetector.isReferenceHeading(text)) {
                    inRef = true
                }

                // 텍스트 내 인라인 각주 표기(1), ¹, [1], *, **) 중 이 페이지에 실제 각주가 있는 것 매칭
                val allRefs = currentRefs.toMutableList()
                if (pageFootnoteNumbers.isNotEmpty()) {
                    for (num in pageFootnoteNumbers) {
                        if (allRefs.any { it.number == num }) continue
                        val escapedNum = Regex.escape(num)
                        val sup = toSuperscript(num)
                        val isSymbol = num.all { it == '*' || it == '†' }
                        val patterns = if (isSymbol) {
                            listOf(
                                Regex("(?<=[가-힣A-Za-z.다요)])\\s*$escapedNum(?!\\*)")
                            )
                        } else {
                            listOf(
                                Regex("(?<=[가-힣A-Za-z.다요)])\\s*$escapedNum\\)"),
                                Regex("\\[$escapedNum\\]"),
                                Regex(Regex.escape(sup))
                            )
                        }
                        for (pat in patterns) {
                            val m = pat.find(text)
                            if (m != null) {
                                allRefs.add(FootnoteRef(num, m.range.first))
                                break
                            }
                        }
                    }
                }

                result.add(
                    ParagraphBlock(
                        index = startIndex + result.size,
                        text = text,
                        isHeading = isHeading,
                        headingLevel = if (isHeading) detectedLevel.coerceAtLeast(1) else 0,
                        pageIndex = currentRects.firstOrNull()?.pageIndex,
                        rects = currentRects.toList(),
                        charRects = normCharRects,
                        footnoteRefs = allRefs.sortedBy { it.charOffset },
                        isReferenceSection = inRef
                    )
                )
            }
            currentText.clear()
            currentRects.clear()
            currentCharRects.clear()
            currentRefs.clear()
            currentIsHeading = false
            currentHeadingLevel = 0
        }

        for (line in lines) {
            val trimmed = line.text.trim()
            if (trimmed.isEmpty()) continue

            val lineHeadingByFont = line.fontSize >= bodyFontSize * 1.18f && trimmed.length <= 75
            val lineHeadingByPattern = HeadingDetector.detectHeadingLevel(trimmed)
            val isHeadingLine = lineHeadingByFont || lineHeadingByPattern > 0

            val prev = prevLine
            val shouldStartNewParagraph = if (prev == null) {
                false
            } else {
                val lineHeight = (prev.bottom - prev.top).coerceAtLeast(0.012f)
                val verticalGap = line.top - prev.bottom
                val jumpedColumn = line.top + 0.08f < prev.top
                val largeGap = verticalGap > lineHeight * 1.45f
                val prevLastChar = prev.text.trim().lastOrNull()
                val prevEndedSentence = prevLastChar != null && prevLastChar in charArrayOf('.', '?', '!', '。')
                val indentedStart = (line.left - prev.left) > 0.025f && prevEndedSentence
                val headingBoundary = isHeadingLine || currentIsHeading
                val refLineBreak = inRef && abs(line.left - prev.left) > 0.015f

                jumpedColumn || largeGap || indentedStart || headingBoundary || refLineBreak
            }

            if (shouldStartNewParagraph) {
                flush()
            }

            val baseOffset = if (currentText.isEmpty()) 0 else currentText.length + 1
            if (currentText.isNotEmpty()) {
                // 영문 하이픈 줄바꿈 복원
                if (currentText.endsWith("-") && trimmed.firstOrNull()?.isLetter() == true) {
                    currentText.deleteCharAt(currentText.length - 1)
                    if (currentCharRects.isNotEmpty()) {
                        currentCharRects.removeAt(currentCharRects.size - 1)
                    }
                } else {
                    currentText.append(' ')
                    currentCharRects.add(null)
                }
            }
            currentText.append(trimmed)
            val lineFallbackRect = TextRect(line.pageIndex, line.left, line.top, line.right, line.bottom)
            if (line.charRects.size == trimmed.length) {
                currentCharRects.addAll(line.charRects)
            } else {
                for (ch in trimmed) {
                    currentCharRects.add(if (ch.isWhitespace()) null else lineFallbackRect)
                }
            }
            currentRects.add(lineFallbackRect)

            for (supRef in line.superscriptRefs) {
                if (supRef.number in pageFootnoteNumbers) {
                    currentRefs.add(FootnoteRef(supRef.number, baseOffset + supRef.charOffset))
                }
            }

            if (isHeadingLine) {
                currentIsHeading = true
                currentHeadingLevel = if (lineHeadingByPattern > 0) lineHeadingByPattern else 1
            }

            prevLine = line
        }

        flush()
        return result
    }

    private fun normalizeSuperscript(raw: String): String {
        return raw.map { superscriptMap[it] ?: it }.joinToString("")
    }

    private fun toSuperscript(num: String): String {
        val rev = superscriptMap.entries.associate { (k, v) -> v to k }
        return num.map { rev[it] ?: it }.joinToString("")
    }

    /**
     * 문단 내 문자 범위(startOffset..endOffset)에 해당하는 문자 좌표들을
     * 같은 페이지·같은 줄 단위로 병합해 깔끔한 문장 형광펜 사각형 리스트를 반환합니다.
     */
    fun sliceRectsForRange(
        charRects: List<TextRect?>,
        startOffset: Int,
        endOffset: Int
    ): List<TextRect> {
        if (charRects.isEmpty()) return emptyList()
        val s = startOffset.coerceIn(0, charRects.size)
        val e = endOffset.coerceIn(s, charRects.size)
        if (e <= s) return emptyList()

        val raw = ArrayList<TextRect>()
        for (i in s until e) {
            charRects[i]?.let { raw.add(it) }
        }
        if (raw.isEmpty()) return emptyList()

        val merged = mutableListOf<TextRect>()
        var cur = raw[0]
        for (i in 1 until raw.size) {
            val next = raw[i]
            val curMidY = (cur.top + cur.bottom) * 0.5f
            val nextMidY = (next.top + next.bottom) * 0.5f
            val curH = (cur.bottom - cur.top).coerceAtLeast(0.008f)
            val sameLine = cur.pageIndex == next.pageIndex && abs(curMidY - nextMidY) <= curH * 0.7f
            if (sameLine) {
                cur = TextRect(
                    pageIndex = cur.pageIndex,
                    left = minOf(cur.left, next.left),
                    top = minOf(cur.top, next.top),
                    right = maxOf(cur.right, next.right),
                    bottom = maxOf(cur.bottom, next.bottom)
                )
            } else {
                merged.add(cur)
                cur = next
            }
        }
        merged.add(cur)
        return merged
    }
}
