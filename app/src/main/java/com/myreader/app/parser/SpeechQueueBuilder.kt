package com.myreader.app.parser

import com.myreader.app.model.FootnoteMode
import com.myreader.app.model.ParsedDocument
import com.myreader.app.model.SmartFilterConfig
import com.myreader.app.model.SpeechLanguage
import com.myreader.app.model.SpeechSegment

/**
 * 파싱된 문서를 문장 단위로 분할하고,
 * 각주 3가지 모드(바로 이어서 / 터치 시 / 건너뛰기)와 스마트 필터를 적용한 재생 큐를 생성합니다.
 */
object SpeechQueueBuilder {

    private val abbreviationEndings = listOf(
        "et al.", "dr.", "prof.", "mr.", "mrs.", "ms.", "fig.", "tab.",
        "eq.", "p.", "pp.", "cf.", "e.g.", "i.e.", "vs.", "no.", "vol.",
        "ibid.", "cit.", "st.", "jr.", "sr."
    )

    data class SentenceSpan(
        val text: String,
        val startOffset: Int,
        val endOffset: Int
    )

    fun splitSentences(text: String): List<SentenceSpan> {
        if (text.isBlank()) return emptyList()
        val spans = mutableListOf<SentenceSpan>()
        var start = 0
        var i = 0
        val len = text.length

        while (i < len) {
            val ch = text[i]
            val isTerminal = ch == '.' || ch == '?' || ch == '!' || ch == '。' || ch == '？' || ch == '！'
            if (isTerminal) {
                var end = i + 1
                // 닫는 따옴표/괄호가 이어지면 함께 포함
                while (end < len && text[end] in charArrayOf('"', '\'', '”', '’', ')', ']', '」', '』')) {
                    end++
                }
                val isEndOrSpace = end >= len || text[end].isWhitespace()
                val shouldSplit = when {
                    !isEndOrSpace -> false
                    ch == '.' && isDecimalOrNumberList(text, i) -> false
                    ch == '.' && endsWithAbbreviation(text, i) -> false
                    else -> true
                }
                if (shouldSplit) {
                    val piece = text.substring(start, end).trim()
                    if (piece.isNotEmpty()) {
                        spans.add(SentenceSpan(piece, start, end))
                    }
                    start = end
                    while (start < len && text[start].isWhitespace()) start++
                    i = start
                    continue
                }
            }
            i++
        }

        if (start < len) {
            val tail = text.substring(start).trim()
            if (tail.isNotEmpty()) {
                spans.add(SentenceSpan(tail, start, len))
            }
        }
        return spans
    }

    fun buildQueue(
        document: ParsedDocument,
        footnoteMode: FootnoteMode,
        filterConfig: SmartFilterConfig,
        announceFootnoteCue: Boolean = true
    ): List<SpeechSegment> {
        val segments = mutableListOf<SpeechSegment>()
        var seq = 0

        for (para in document.paragraphs) {
            if (!para.isHeading && SmartTextProcessor.shouldSkipForTableMath(
                    text = para.text,
                    isTableContent = para.isTableContent,
                    mode = filterConfig.tableMathMode
                )
            ) {
                continue
            }
            val spans = if (para.isHeading) {
                listOf(SentenceSpan(para.text, 0, para.text.length))
            } else {
                splitSentences(para.text)
            }

            spans.forEachIndexed { sentIdx, span ->
                // 이 문장 범위에 속한 각주 참조 추출
                val sentenceRefs = para.footnoteRefs
                    .filter { ref ->
                        ref.charOffset in span.startOffset..span.endOffset ||
                            (sentIdx == spans.lastIndex && ref.charOffset >= span.startOffset)
                    }
                    .map { it.number }
                    .distinct()

                val language = SmartTextProcessor.detectLanguage(span.text)
                val spoken = SmartTextProcessor.processForSpeech(span.text, filterConfig, language)

                if (spoken.isNotBlank()) {
                    val sentRects = if (para.charRects.isNotEmpty()) {
                        PdfLayoutAnalyzer.sliceRectsForRange(para.charRects, span.startOffset, span.endOffset)
                    } else {
                        para.rects
                    }
                    segments.add(
                        SpeechSegment(
                            id = "seg_${seq++}",
                            paragraphIndex = para.index,
                            sentenceIndexInParagraph = sentIdx,
                            displayText = span.text,
                            spokenText = spoken,
                            startOffset = span.startOffset,
                            endOffset = span.endOffset,
                            rects = sentRects,
                            isHeading = para.isHeading,
                            headingLevel = para.headingLevel,
                            isFootnote = false,
                            footnoteNumber = null,
                            language = language,
                            isReferenceSection = para.isReferenceSection,
                            footnoteRefs = if (footnoteMode == FootnoteMode.SKIP) emptyList() else sentenceRefs,
                            pageIndex = sentRects.firstOrNull()?.pageIndex ?: para.pageIndex
                        )
                    )
                }

                // 기본 모드(INLINE_READ): 해당 문장의 각주를 바로 이어서 큐에 삽입
                if (footnoteMode == FootnoteMode.INLINE_READ && sentenceRefs.isNotEmpty()) {
                    for (fnNum in sentenceRefs) {
                        val fnItem = document.footnotes[fnNum] ?: continue
                        val fnLang = SmartTextProcessor.detectLanguage(fnItem.text)
                        val fnProcessed = SmartTextProcessor.processForSpeech(fnItem.text, filterConfig, fnLang)
                        if (fnProcessed.isBlank()) continue

                        val isSymbolFn = fnNum == "*" || fnNum == "**" || fnNum == "***" || fnNum == "†" || fnNum == "‡"
                        val fnLabelKo = when (fnNum) {
                            "*" -> "별표 각주"
                            "**" -> "별표 두 개 각주"
                            else -> if (isSymbolFn) "각주" else "각주 ${fnNum}번"
                        }
                        val fnLabelEn = if (isSymbolFn) "Footnote" else "Footnote $fnNum"
                        val fnSpoken = if (announceFootnoteCue) {
                            if (fnLang == SpeechLanguage.KOREAN) {
                                "$fnLabelKo. $fnProcessed 각주 끝."
                            } else {
                                "$fnLabelEn. $fnProcessed End of footnote."
                            }
                        } else {
                            fnProcessed
                        }

                        segments.add(
                            SpeechSegment(
                                id = "seg_${seq++}",
                                paragraphIndex = para.index,
                                sentenceIndexInParagraph = sentIdx,
                                displayText = "[각주 $fnNum] ${fnItem.text}",
                                spokenText = fnSpoken,
                                isFootnote = true,
                                footnoteNumber = fnNum,
                                language = fnLang,
                                isReferenceSection = para.isReferenceSection,
                                pageIndex = fnItem.pageIndex ?: para.pageIndex
                            )
                        )
                    }
                }
            }
        }

        return segments
    }

    private fun isDecimalOrNumberList(text: String, dotIdx: Int): Boolean {
        val prev = text.getOrNull(dotIdx - 1)
        val next = text.getOrNull(dotIdx + 1)
        if (prev != null && prev.isDigit() && next != null && next.isDigit()) return true
        // 문장 맨 앞의 "1. 서론" 같은 번호 목록
        val prefix = text.substring(0, dotIdx).trim()
        if (prefix.length <= 4 && prefix.all { it.isDigit() || it in "ⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩIVX" }) return true
        return false
    }

    private fun endsWithAbbreviation(text: String, dotIdx: Int): Boolean {
        val windowStart = (dotIdx - 10).coerceAtLeast(0)
        val suffix = text.substring(windowStart, dotIdx + 1).lowercase()
        return abbreviationEndings.any { suffix.endsWith(it) }
    }
}
