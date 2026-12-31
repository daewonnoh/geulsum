package com.myreader.app.parser

import com.myreader.app.model.DocumentFormat
import com.myreader.app.model.FootnoteItem
import com.myreader.app.model.FootnoteRef
import com.myreader.app.model.ParagraphBlock
import com.myreader.app.model.ParsedDocument
import com.myreader.app.model.TocEntry
import java.io.InputStream
import java.nio.charset.Charset

/**
 * 순수 Kotlin 기반 초경량 Markdown(.md/.markdown) 및 일반 텍스트(.txt) 파서 (+0KB).
 * - UTF-8(BOM 제거) 우선 디코딩 후 깨짐 발생 시 CP949/EUC-KR 자동 폴백
 * - YAML Frontmatter 제외 및 title 추출
 * - # 헤딩 목차(TOC), [^1] 각주 3모드 연동, 인라인 마크다운 기호 정제
 * - DocxOriginalView(WebView) 호환 문장 <span> 바인딩 리치 HTML 생성
 */
object MarkdownTxtParser {

    private val FOOTNOTE_DEF_REGEX = Regex("^\\[\\^([^\\]]+)]:\\s*(.+)$")
    private val FOOTNOTE_REF_REGEX = Regex("\\[\\^([^\\]]+)]")
    private val HEADING_REGEX = Regex("^(#{1,6})\\s+(.+?)\\s*#*$")
    private val LIST_ITEM_REGEX = Regex("^\\s*(?:[-*+]|\\d+[.)])\\s+(.+)$")
    private val BLOCKQUOTE_REGEX = Regex("^\\s*>\\s?(.*)$")
    private val TABLE_SEP_REGEX = Regex("^\\s*\\|?[\\s:|-]+\\|?\\s*$")

    fun parse(
        inputStream: InputStream,
        documentId: String,
        title: String,
        format: DocumentFormat,
        localFilePath: String? = null
    ): ParsedDocument {
        val rawBytes = inputStream.readBytes()
        val rawText = decodeText(rawBytes)
        return if (format == DocumentFormat.MARKDOWN) {
            parseMarkdown(rawText, documentId, title, localFilePath)
        } else {
            parsePlainText(rawText, documentId, title, localFilePath)
        }
    }

    internal fun decodeText(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val utf8 = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        val replacementCount = utf8.count { it == '\uFFFD' }
        if (replacementCount == 0) return utf8
        return runCatching {
            val cp949 = Charset.forName("MS949")
            String(bytes, cp949).removePrefix("\uFEFF")
        }.getOrDefault(utf8)
    }

    private fun parseMarkdown(
        rawText: String,
        documentId: String,
        fallbackTitle: String,
        localFilePath: String?
    ): ParsedDocument {
        val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n")
        val (frontmatterTitle, bodyStartText) = stripFrontmatter(normalized)
        val resolvedTitle = frontmatterTitle?.takeIf { it.isNotBlank() } ?: fallbackTitle

        val allLines = bodyStartText.split("\n")

        // 1. 각주 정의 사전 수집 ([^id]: 내용)
        val rawFootnoteDefs = linkedMapOf<String, String>()
        val contentLines = mutableListOf<String>()
        var i = 0
        while (i < allLines.size) {
            val line = allLines[i]
            val fnMatch = FOOTNOTE_DEF_REGEX.matchEntire(line.trim())
            if (fnMatch != null) {
                val fnId = fnMatch.groupValues[1].trim()
                val fnText = StringBuilder(fnMatch.groupValues[2].trim())
                // 이어지는 들여쓰기 연속 줄 포함
                while (i + 1 < allLines.size && allLines[i + 1].startsWith("  ") && !FOOTNOTE_DEF_REGEX.matches(allLines[i + 1].trim())) {
                    fnText.append(' ').append(allLines[i + 1].trim())
                    i++
                }
                rawFootnoteDefs[fnId] = cleanInlineMarkdown(fnText.toString())
            } else {
                contentLines.add(line)
            }
            i++
        }

        val paragraphs = mutableListOf<ParagraphBlock>()
        val toc = mutableListOf<TocEntry>()
        val mappedFootnotes = linkedMapOf<String, FootnoteItem>()
        val footnoteIdToNum = mutableMapOf<String, String>()
        var nextFnNum = 1
        var inReferenceSection = false
        val htmlBody = StringBuilder()

        fun resolveFootnoteNum(fnId: String): String? {
            footnoteIdToNum[fnId]?.let { return it }
            val def = rawFootnoteDefs[fnId] ?: return null
            val num = nextFnNum++.toString()
            footnoteIdToNum[fnId] = num
            mappedFootnotes[num] = FootnoteItem(number = num, text = def)
            return num
        }

        fun appendParagraphBlock(
            rawBlock: String,
            headingLevel: Int,
            htmlTag: String,
            cssClass: String? = null,
            isTableContent: Boolean = false
        ) {
            val (cleanText, fnRefs) = extractFootnotesAndClean(rawBlock, ::resolveFootnoteNum)
            if (cleanText.isBlank()) return

            val effectiveHeading = if (headingLevel > 0) headingLevel else HeadingDetector.detectHeadingLevel(cleanText)
            if (HeadingDetector.isReferenceHeading(cleanText)) {
                inReferenceSection = true
            }

            val paraIdx = paragraphs.size
            val isHeading = effectiveHeading > 0
            paragraphs.add(
                ParagraphBlock(
                    index = paraIdx,
                    text = cleanText,
                    isHeading = isHeading,
                    headingLevel = effectiveHeading,
                    isReferenceSection = inReferenceSection,
                    isTableContent = isTableContent,
                    footnoteRefs = fnRefs
                )
            )
            if (isHeading) {
                toc.add(TocEntry(title = cleanText, paragraphIndex = paraIdx, level = effectiveHeading))
            }

            val clsAttr = if (cssClass != null) " class=\"$cssClass\"" else ""
            htmlBody.append("<").append(htmlTag).append(clsAttr).append(">")
            val spans = if (isHeading) {
                listOf(SpeechQueueBuilder.SentenceSpan(cleanText, 0, cleanText.length))
            } else {
                SpeechQueueBuilder.splitSentences(cleanText)
            }
            for (si in spans.indices) {
                val sp = spans[si]
                if (si > 0) htmlBody.append(' ')
                htmlBody.append("<span class=\"seg\" data-p=\"")
                    .append(paraIdx)
                    .append("\" data-s=\"")
                    .append(si)
                    .append("\">")
                    .append(escapeHtml(sp.text))
                    .append("</span>")
                val attached = fnRefs.filter { ref ->
                    ref.charOffset in sp.startOffset..sp.endOffset
                }.distinctBy { it.number }
                for (ref in attached) {
                    htmlBody.append("<sup class=\"fn-ref\" data-fn=\"")
                        .append(escapeHtml(ref.number))
                        .append("\">")
                        .append(escapeHtml(ref.number))
                        .append("</sup>")
                }
            }
            htmlBody.append("</").append(htmlTag).append(">")
        }

        val paraBuf = mutableListOf<String>()
        fun flushParaBuf() {
            if (paraBuf.isEmpty()) return
            val joined = paraBuf.joinToString(" ").trim()
            paraBuf.clear()
            if (joined.isNotEmpty()) {
                appendParagraphBlock(joined, 0, "p")
            }
        }

        var idx = 0
        while (idx < contentLines.size) {
            val line = contentLines[idx]
            val trimmed = line.trim()

            // 코드 펜스 블록 (```)
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                flushParaBuf()
                val fence = trimmed.take(3)
                val codeLines = mutableListOf<String>()
                idx++
                while (idx < contentLines.size && !contentLines[idx].trim().startsWith(fence)) {
                    codeLines.add(contentLines[idx])
                    idx++
                }
                val codeContent = codeLines.joinToString("\n").trim()
                if (codeContent.isNotEmpty()) {
                    htmlBody.append("<pre class=\"md-code\"><code>")
                        .append(escapeHtml(codeContent))
                        .append("</code></pre>")
                }
                idx++
                continue
            }

            // 빈 줄
            if (trimmed.isEmpty()) {
                flushParaBuf()
                idx++
                continue
            }

            // 수평선
            if (Regex("^(?:-{3,}|\\*{3,}|_{3,})$").matches(trimmed)) {
                flushParaBuf()
                htmlBody.append("<hr class=\"md-hr\" />")
                idx++
                continue
            }

            // 헤딩
            val hMatch = HEADING_REGEX.matchEntire(trimmed)
            if (hMatch != null) {
                flushParaBuf()
                val lvl = hMatch.groupValues[1].length.coerceIn(1, 3)
                appendParagraphBlock(hMatch.groupValues[2].trim(), lvl, "h$lvl")
                idx++
                continue
            }

            // 인용구
            val bqMatch = BLOCKQUOTE_REGEX.matchEntire(line)
            if (bqMatch != null) {
                flushParaBuf()
                val qLines = mutableListOf(bqMatch.groupValues[1].trim())
                while (idx + 1 < contentLines.size) {
                    val nextBq = BLOCKQUOTE_REGEX.matchEntire(contentLines[idx + 1]) ?: break
                    qLines.add(nextBq.groupValues[1].trim())
                    idx++
                }
                appendParagraphBlock(qLines.joinToString(" "), 0, "blockquote", "md-quote")
                idx++
                continue
            }

            // 파이프 표
            if (trimmed.startsWith("|") && trimmed.endsWith("|") &&
                idx + 1 < contentLines.size && TABLE_SEP_REGEX.matches(contentLines[idx + 1].trim())
            ) {
                flushParaBuf()
                val tableRows = mutableListOf<String>()
                while (idx < contentLines.size && contentLines[idx].trim().startsWith("|")) {
                    tableRows.add(contentLines[idx].trim())
                    idx++
                }
                htmlBody.append("<table class=\"md-table\">")
                tableRows.forEachIndexed { rIdx, row ->
                    if (rIdx == 1 && TABLE_SEP_REGEX.matches(row)) return@forEachIndexed
                    val cells = row.trim('|').split('|').map { cleanInlineMarkdown(it.trim()) }
                    val cellTag = if (rIdx == 0) "th" else "td"
                    htmlBody.append("<tr>")
                    for (c in cells) {
                        htmlBody.append("<$cellTag>").append(escapeHtml(c)).append("</$cellTag>")
                    }
                    htmlBody.append("</tr>")
                }
                htmlBody.append("</table>")
                continue
            }

            // 목록 항목
            val listMatch = LIST_ITEM_REGEX.matchEntire(line)
            if (listMatch != null) {
                flushParaBuf()
                appendParagraphBlock(listMatch.groupValues[1].trim(), 0, "p", "md-li")
                idx++
                continue
            }

            paraBuf.add(trimmed)
            idx++
        }
        flushParaBuf()

        if (paragraphs.isEmpty()) {
            throw IllegalArgumentException("Markdown 파일에서 읽을 수 있는 본문을 찾을 수 없습니다.")
        }

        return ParsedDocument(
            id = documentId,
            title = resolvedTitle,
            format = DocumentFormat.MARKDOWN,
            localFilePath = localFilePath,
            paragraphs = paragraphs,
            footnotes = mappedFootnotes,
            toc = toc,
            pageCount = 1,
            richHtml = wrapHtmlDocument(htmlBody.toString())
        )
    }

    private fun parsePlainText(
        rawText: String,
        documentId: String,
        title: String,
        localFilePath: String?
    ): ParsedDocument {
        val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n")
        val blocks = normalized.split(Regex("\\n\\s*\\n+"))
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }

        if (blocks.isEmpty()) {
            throw IllegalArgumentException("텍스트 파일에 내용이 없습니다.")
        }

        val paragraphs = mutableListOf<ParagraphBlock>()
        val toc = mutableListOf<TocEntry>()
        var inReferenceSection = false
        val htmlBody = StringBuilder()

        for (block in blocks) {
            val headingLevel = HeadingDetector.detectHeadingLevel(block)
            if (HeadingDetector.isReferenceHeading(block)) {
                inReferenceSection = true
            }
            val paraIdx = paragraphs.size
            val isHeading = headingLevel > 0
            paragraphs.add(
                ParagraphBlock(
                    index = paraIdx,
                    text = block,
                    isHeading = isHeading,
                    headingLevel = headingLevel,
                    isReferenceSection = inReferenceSection
                )
            )
            if (isHeading) {
                toc.add(TocEntry(title = block, paragraphIndex = paraIdx, level = headingLevel))
            }

            val htmlTag = when {
                headingLevel == 1 -> "h1"
                headingLevel == 2 -> "h2"
                headingLevel >= 3 -> "h3"
                else -> "p"
            }
            htmlBody.append("<").append(htmlTag).append(">")
            val spans = if (isHeading) {
                listOf(SpeechQueueBuilder.SentenceSpan(block, 0, block.length))
            } else {
                SpeechQueueBuilder.splitSentences(block)
            }
            for (si in spans.indices) {
                if (si > 0) htmlBody.append(' ')
                htmlBody.append("<span class=\"seg\" data-p=\"")
                    .append(paraIdx)
                    .append("\" data-s=\"")
                    .append(si)
                    .append("\">")
                    .append(escapeHtml(spans[si].text))
                    .append("</span>")
            }
            htmlBody.append("</").append(htmlTag).append(">")
        }

        return ParsedDocument(
            id = documentId,
            title = title,
            format = DocumentFormat.TXT,
            localFilePath = localFilePath,
            paragraphs = paragraphs,
            footnotes = emptyMap(),
            toc = toc,
            pageCount = 1,
            richHtml = wrapHtmlDocument(htmlBody.toString())
        )
    }

    internal fun stripFrontmatter(text: String): Pair<String?, String> {
        if (!text.startsWith("---\n")) return null to text
        val endIdx = text.indexOf("\n---\n", startIndex = 4)
        if (endIdx < 0) return null to text
        val yaml = text.substring(4, endIdx)
        val body = text.substring(endIdx + 5)
        val titleLine = yaml.lineSequence()
            .firstOrNull { it.trim().startsWith("title:") }
            ?.substringAfter("title:")
            ?.trim()
            ?.trim('"', '\'')
        return titleLine to body
    }

    private fun extractFootnotesAndClean(
        raw: String,
        resolveFootnoteNum: (String) -> String?
    ): Pair<String, List<FootnoteRef>> {
        val preCleaned = cleanInlineMarkdown(raw)
        val out = StringBuilder()
        val refs = mutableListOf<FootnoteRef>()
        var cursor = 0
        for (m in FOOTNOTE_REF_REGEX.findAll(preCleaned)) {
            out.append(preCleaned, cursor, m.range.first)
            val fnNum = resolveFootnoteNum(m.groupValues[1].trim())
            if (fnNum != null) {
                refs.add(FootnoteRef(number = fnNum, charOffset = out.length))
            }
            cursor = m.range.last + 1
        }
        out.append(preCleaned, cursor, preCleaned.length)
        return out.toString().replace(Regex("\\s{2,}"), " ").trim() to refs
    }

    internal fun cleanInlineMarkdown(input: String): String {
        return input
            // 이미지: ![alt](url) -> alt
            .replace(Regex("!\\[([^\\]]*)]\\([^)]+\\)"), "$1")
            // 링크: [text](url) -> text
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            // 굵게/기울임/취소선/인라인 코드
            .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
            .replace(Regex("__(.+?)__"), "$1")
            .replace(Regex("~~(.+?)~~"), "$1")
            .replace(Regex("\\*([^*]+)\\*"), "$1")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    private fun escapeHtml(s: String): String {
        return s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }

    private fun wrapHtmlDocument(bodyContent: String): String {
        return """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8" />
            <meta name="viewport" content="width=device-width, initial-scale=1.0" />
            <style>
              :root {
                --bg: #ffffff;
                --ink: #1e293b;
                --muted: #64748b;
                --accent: #2563eb;
                --active-hl: rgba(59, 130, 246, 0.22);
                --border: #e2e8f0;
                --font-size: 16px;
              }
              html, body {
                margin: 0;
                min-height: 100%;
                height: auto;
                overflow-x: hidden;
                overflow-y: auto;
                -webkit-overflow-scrolling: touch;
                touch-action: pan-y pinch-zoom;
              }
              body {
                padding: 18px 16px 80px 16px;
                background: var(--bg);
                color: var(--ink);
                font-size: var(--font-size);
                line-height: 1.8;
                font-family: sans-serif;
                word-break: keep-all;
                -webkit-user-select: none;
                user-select: none;
                -webkit-touch-callout: none;
              }
              h1 { font-size: 1.45em; line-height: 1.4; margin: 1.1em 0 0.6em; }
              h2 { font-size: 1.25em; line-height: 1.45; margin: 1.0em 0 0.5em; }
              h3 { font-size: 1.1em; line-height: 1.5; margin: 0.9em 0 0.45em; }
              p { margin: 0.65em 0; }
              .md-quote {
                margin: 0.85em 0;
                padding: 0.6em 0.9em;
                border-left: 3px solid var(--accent);
                color: var(--muted);
              }
              .md-li { padding-left: 0.8em; }
              .md-li::before { content: "• "; color: var(--accent); font-weight: 700; }
              .md-hr { border: none; border-top: 1px solid var(--border); margin: 1.4em 0; }
              .md-code {
                overflow-x: auto;
                padding: 12px;
                border-radius: 8px;
                border: 1px solid var(--border);
                font-size: 0.86em;
                line-height: 1.55;
              }
              .md-table {
                width: 100%;
                border-collapse: collapse;
                margin: 1em 0;
                font-size: 0.9em;
              }
              .md-table th, .md-table td {
                border: 1px solid var(--border);
                padding: 6px 8px;
                text-align: left;
              }
              .seg { border-radius: 4px; padding: 1px 0; }
              .seg.active { background: var(--active-hl); }
              .fn-ref {
                color: var(--accent);
                font-weight: 700;
                font-size: 0.72em;
                margin-left: 2px;
                padding: 0 3px;
                cursor: pointer;
              }
            </style>
            </head>
            <body>
            $bodyContent
            <script>
              let activeEl = null;
              function setActiveSegment(p, s, shouldScroll) {
                if (activeEl) { activeEl.classList.remove('active'); activeEl = null; }
                const el = document.querySelector('.seg[data-p="' + p + '"][data-s="' + s + '"]');
                if (el) {
                  el.classList.add('active');
                  activeEl = el;
                  if (shouldScroll !== false) {
                    el.scrollIntoView({ behavior: 'smooth', block: 'center' });
                  }
                }
              }
              function setAnnotations(list) {
                document.querySelectorAll('.seg').forEach(el => { el.style.backgroundColor = ''; });
                if (!Array.isArray(list)) return;
                for (const item of list) {
                  const el = document.querySelector('.seg[data-p="' + item.p + '"][data-s="' + item.s + '"]');
                  if (el) { el.style.backgroundColor = item.color; }
                }
              }
              function applyAppearance(bg, ink, muted, accent, activeHl, border, fontSizePx) {
                const root = document.documentElement.style;
                root.setProperty('--bg', bg);
                root.setProperty('--ink', ink);
                root.setProperty('--muted', muted);
                root.setProperty('--accent', accent);
                root.setProperty('--active-hl', activeHl);
                root.setProperty('--border', border);
                root.setProperty('--font-size', fontSizePx + 'px');
              }
              let pressTimer = null;
              document.addEventListener('pointerdown', function(e) {
                const seg = e.target.closest('.seg');
                if (!seg) return;
                pressTimer = setTimeout(function() {
                  pressTimer = null;
                  if (window.DocxBridge) window.DocxBridge.onLongPressSegment(parseInt(seg.dataset.p), parseInt(seg.dataset.s));
                }, 500);
              });
              document.addEventListener('pointerup', function() { if (pressTimer) { clearTimeout(pressTimer); pressTimer = null; } });
              document.addEventListener('pointermove', function() { if (pressTimer) { clearTimeout(pressTimer); pressTimer = null; } });
              document.addEventListener('dblclick', function(e) {
                const seg = e.target.closest('.seg');
                if (!seg) return;
                if (window.DocxBridge) window.DocxBridge.onDoubleTapSegment(parseInt(seg.dataset.p), parseInt(seg.dataset.s));
              });
              document.addEventListener('click', function(e) {
                const fn = e.target.closest('.fn-ref');
                if (!fn) return;
                e.stopPropagation();
                if (window.DocxBridge) window.DocxBridge.onFootnoteClick(fn.dataset.fn);
              });
            </script>
            </body>
            </html>
        """.trimIndent()
    }
}
