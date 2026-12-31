package com.myreader.app.parser

import android.util.Base64
import com.myreader.app.model.ParagraphBlock
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * DOCX XML(document.xml, rels, media)을 문장 단위 <span>이 바인딩된
 * 오프라인 리치 HTML로 변환합니다.
 */
object DocxHtmlBuilder {

    private data class RunSpan(
        val start: Int,
        val end: Int,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val strike: Boolean = false,
        val colorHex: String? = null,
        val fontSizePt: Float? = null,
        val vertAlign: String? = null
    )

    fun buildHtml(
        documentBytes: ByteArray,
        relsBytes: ByteArray?,
        mediaEntries: Map<String, ByteArray>,
        paragraphs: List<ParagraphBlock>,
        footnoteIdToNumber: Map<String, String>
    ): String {
        val doc = parseXml(documentBytes)
        val relsMap = relsBytes?.let { parseRels(it) } ?: emptyMap()

        val bodyElem = findFirstChildByLocalName(doc.documentElement, "body")
            ?: return "<html><body></body></html>"

        val bodyHtml = StringBuilder()
        var paraCursor = 0

        val children = bodyElem.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val elem = child as Element
            when (localName(elem)) {
                "p" -> {
                    val (html, consumed) = renderParagraph(
                        pElem = elem,
                        paragraphs = paragraphs,
                        paraCursor = paraCursor,
                        relsMap = relsMap,
                        mediaEntries = mediaEntries,
                        footnoteIdToNumber = footnoteIdToNumber
                    )
                    bodyHtml.append(html)
                    paraCursor += consumed
                }
                "tbl" -> {
                    val (html, consumed) = renderTable(
                        tblElem = elem,
                        paragraphs = paragraphs,
                        paraCursor = paraCursor,
                        relsMap = relsMap,
                        mediaEntries = mediaEntries,
                        footnoteIdToNumber = footnoteIdToNumber
                    )
                    bodyHtml.append(html)
                    paraCursor += consumed
                }
            }
        }

        return """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8" />
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes" />
            <style>
              :root {
                --bg: #FAF8F5;
                --ink: #1C1B1F;
                --muted: #6E6A73;
                --accent: #3B5BDB;
                --active-hl: rgba(255, 224, 102, 0.55);
                --border: #D8D4CC;
                --font-size: 16px;
              }
              body {
                margin: 0;
                padding: 16px 18px 40px 18px;
                background: var(--bg);
                color: var(--ink);
                font-size: var(--font-size);
                line-height: 1.65;
                font-family: -apple-system, BlinkMacSystemFont, "Noto Sans KR", sans-serif;
                word-break: keep-all;
                overflow-wrap: break-word;
                -webkit-user-select: none;
                user-select: none;
                -webkit-touch-callout: none;
              }
              h1 { font-size: 1.35em; margin: 1.0em 0 0.45em; line-height: 1.35; }
              h2 { font-size: 1.18em; margin: 0.9em 0 0.4em; line-height: 1.4; }
              h3 { font-size: 1.06em; margin: 0.8em 0 0.35em; line-height: 1.45; }
              p { margin: 0 0 0.75em; }
              table {
                width: 100%;
                border-collapse: collapse;
                margin: 12px 0;
                font-size: 0.92em;
              }
              th, td {
                border: 1px solid var(--border);
                padding: 6px 8px;
                vertical-align: top;
              }
              td p:last-child { margin-bottom: 0; }
              img {
                max-width: 100%;
                height: auto;
                display: block;
                margin: 8px auto;
                border-radius: 4px;
              }
              .seg {
                border-radius: 3px;
                transition: background-color 0.15s ease;
              }
              .seg.active {
                background-color: var(--active-hl) !important;
              }
              .fn-ref {
                color: var(--accent);
                font-weight: 600;
                cursor: pointer;
                padding: 0 2px;
              }
            </style>
            </head>
            <body>
            $bodyHtml
            <script>
              let activeEl = null;
              function setActiveSegment(p, s) {
                if (activeEl) {
                  activeEl.classList.remove('active');
                  activeEl = null;
                }
                const el = document.querySelector('.seg[data-p="' + p + '"][data-s="' + s + '"]');
                if (el) {
                  el.classList.add('active');
                  activeEl = el;
                  el.scrollIntoView({ behavior: 'smooth', block: 'center' });
                }
              }
              function setAnnotations(list) {
                document.querySelectorAll('.seg').forEach(el => {
                  el.style.backgroundColor = '';
                });
                if (!Array.isArray(list)) return;
                for (const item of list) {
                  const el = document.querySelector('.seg[data-p="' + item.p + '"][data-s="' + item.s + '"]');
                  if (el) {
                    el.style.backgroundColor = item.color;
                  }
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
                  if (window.DocxBridge) {
                    window.DocxBridge.onLongPressSegment(parseInt(seg.dataset.p), parseInt(seg.dataset.s));
                  }
                }, 500);
              });
              document.addEventListener('pointerup', function() {
                if (pressTimer) { clearTimeout(pressTimer); pressTimer = null; }
              });
              document.addEventListener('pointermove', function() {
                if (pressTimer) { clearTimeout(pressTimer); pressTimer = null; }
              });
              document.addEventListener('dblclick', function(e) {
                const seg = e.target.closest('.seg');
                if (!seg) return;
                if (window.DocxBridge) {
                  window.DocxBridge.onDoubleTapSegment(parseInt(seg.dataset.p), parseInt(seg.dataset.s));
                }
              });
              document.addEventListener('click', function(e) {
                const fn = e.target.closest('.fn-ref');
                if (!fn) return;
                e.stopPropagation();
                if (window.DocxBridge) {
                  window.DocxBridge.onFootnoteClick(fn.dataset.fn);
                }
              });
            </script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun renderParagraph(
        pElem: Element,
        paragraphs: List<ParagraphBlock>,
        paraCursor: Int,
        relsMap: Map<String, String>,
        mediaEntries: Map<String, ByteArray>,
        footnoteIdToNumber: Map<String, String>
    ): Pair<String, Int> {
        val textBuilder = StringBuilder()
        val runSpans = mutableListOf<RunSpan>()
        val imageHtmls = mutableListOf<String>()
        val fnPositions = mutableListOf<Pair<Int, String>>()

        collectParagraphRuns(
            node = pElem,
            textBuilder = textBuilder,
            runSpans = runSpans,
            imageHtmls = imageHtmls,
            fnPositions = fnPositions,
            relsMap = relsMap,
            mediaEntries = mediaEntries,
            footnoteIdToNumber = footnoteIdToNumber
        )

        val rawText = textBuilder.toString()
        val trimmed = rawText.replace(Regex("[ \\t\\x0B\\f\\r]+"), " ").trim()
        if (trimmed.isBlank() && imageHtmls.isEmpty()) {
            return "" to 0
        }

        val alignStyle = extractParagraphAlignCss(pElem)
        val styleAttr = if (alignStyle.isNotEmpty()) " style=\"$alignStyle\"" else ""

        if (trimmed.isBlank()) {
            return "<p$styleAttr>${imageHtmls.joinToString("")}</p>\n" to 0
        }

        val matchedPara = paragraphs.getOrNull(paraCursor)
        val pIdx = matchedPara?.index ?: paraCursor
        val tag = when {
            matchedPara?.isHeading == true && matchedPara.headingLevel == 1 -> "h1"
            matchedPara?.isHeading == true && matchedPara.headingLevel == 2 -> "h2"
            matchedPara?.isHeading == true -> "h3"
            else -> "p"
        }

        val spans = if (matchedPara?.isHeading == true) {
            listOf(SpeechQueueBuilder.SentenceSpan(matchedPara.text, 0, matchedPara.text.length))
        } else {
            SpeechQueueBuilder.splitSentences(matchedPara?.text ?: trimmed)
        }

        val inner = StringBuilder()
        if (spans.isEmpty()) {
            inner.append(escapeHtml(trimmed))
        } else {
            val targetText = matchedPara?.text ?: trimmed
            spans.forEachIndexed { sIdx, span ->
                val s = span.startOffset.coerceIn(0, targetText.length)
                val e = span.endOffset.coerceIn(s, targetText.length)
                inner.append("<span class=\"seg\" data-p=\"$pIdx\" data-s=\"$sIdx\">")
                inner.append(renderStyledSlice(targetText, s, e, runSpans, fnPositions))
                inner.append("</span> ")
            }
        }
        for (img in imageHtmls) {
            inner.append(img)
        }

        return "<$tag$styleAttr>$inner</$tag>\n" to 1
    }

    private fun renderStyledSlice(
        text: String,
        start: Int,
        end: Int,
        runSpans: List<RunSpan>,
        fnPositions: List<Pair<Int, String>>
    ): String {
        if (end <= start) return ""
        val sb = StringBuilder()
        var pos = start
        val relevantRuns = runSpans.filter { it.end > start && it.start < end }.sortedBy { it.start }
        val relevantFns = fnPositions.filter { it.first in start..end }.sortedBy { it.first }
        var fnIdx = 0

        fun emitFootnotesUpTo(offset: Int) {
            while (fnIdx < relevantFns.size && relevantFns[fnIdx].first <= offset) {
                val num = relevantFns[fnIdx].second
                sb.append("<sup class=\"fn-ref\" data-fn=\"$num\">$num</sup>")
                fnIdx++
            }
        }

        if (relevantRuns.isEmpty()) {
            while (pos < end) {
                val nextFn = relevantFns.getOrNull(fnIdx)?.first?.coerceIn(pos, end) ?: end
                if (nextFn > pos) {
                    sb.append(escapeHtml(text.substring(pos, nextFn)))
                    pos = nextFn
                }
                emitFootnotesUpTo(pos)
                if (pos == nextFn && fnIdx >= relevantFns.size) break
            }
            if (pos < end) sb.append(escapeHtml(text.substring(pos, end)))
            emitFootnotesUpTo(end)
            return sb.toString()
        }

        for (run in relevantRuns) {
            val rs = run.start.coerceIn(pos, end)
            val re = run.end.coerceIn(rs, end)
            if (rs > pos) {
                sb.append(escapeHtml(text.substring(pos, rs)))
                pos = rs
            }
            emitFootnotesUpTo(pos)
            if (re > rs) {
                val slice = escapeHtml(text.substring(rs, re))
                sb.append(wrapWithRunStyle(slice, run))
                pos = re
            }
            emitFootnotesUpTo(pos)
        }
        if (pos < end) {
            sb.append(escapeHtml(text.substring(pos, end)))
        }
        emitFootnotesUpTo(end)
        return sb.toString()
    }

    private fun wrapWithRunStyle(escapedText: String, run: RunSpan): String {
        var out = escapedText
        if (run.bold) out = "<strong>$out</strong>"
        if (run.italic) out = "<em>$out</em>"
        if (run.underline) out = "<u>$out</u>"
        if (run.strike) out = "<s>$out</s>"
        if (run.vertAlign == "superscript") out = "<sup>$out</sup>"
        else if (run.vertAlign == "subscript") out = "<sub>$out</sub>"
        if (!run.colorHex.isNullOrBlank()) {
            out = "<span style=\"color:#${run.colorHex};\">$out</span>"
        }
        return out
    }

    private fun renderTable(
        tblElem: Element,
        paragraphs: List<ParagraphBlock>,
        paraCursor: Int,
        relsMap: Map<String, String>,
        mediaEntries: Map<String, ByteArray>,
        footnoteIdToNumber: Map<String, String>
    ): Pair<String, Int> {
        val sb = StringBuilder("<table>\n")
        var consumedTotal = 0
        val rows = tblElem.childNodes
        for (i in 0 until rows.length) {
            val rNode = rows.item(i)
            if (rNode.nodeType != Node.ELEMENT_NODE) continue
            val rElem = rNode as Element
            if (localName(rElem) != "tr") continue
            sb.append("<tr>")
            val cells = rElem.childNodes
            for (j in 0 until cells.length) {
                val cNode = cells.item(j)
                if (cNode.nodeType != Node.ELEMENT_NODE) continue
                val cElem = cNode as Element
                if (localName(cElem) != "tc") continue
                val colspan = extractGridSpan(cElem)
                val colAttr = if (colspan > 1) " colspan=\"$colspan\"" else ""
                sb.append("<td$colAttr>")
                val pNodes = cElem.childNodes
                for (k in 0 until pNodes.length) {
                    val pNode = pNodes.item(k)
                    if (pNode.nodeType != Node.ELEMENT_NODE) continue
                    val pElem = pNode as Element
                    if (localName(pElem) == "p") {
                        val (pHtml, consumed) = renderParagraph(
                            pElem = pElem,
                            paragraphs = paragraphs,
                            paraCursor = paraCursor + consumedTotal,
                            relsMap = relsMap,
                            mediaEntries = mediaEntries,
                            footnoteIdToNumber = footnoteIdToNumber
                        )
                        sb.append(pHtml)
                        consumedTotal += consumed
                    }
                }
                sb.append("</td>")
            }
            sb.append("</tr>\n")
        }
        sb.append("</table>\n")
        return sb.toString() to consumedTotal
    }

    private fun collectParagraphRuns(
        node: Node,
        textBuilder: StringBuilder,
        runSpans: MutableList<RunSpan>,
        imageHtmls: MutableList<String>,
        fnPositions: MutableList<Pair<Int, String>>,
        relsMap: Map<String, String>,
        mediaEntries: Map<String, ByteArray>,
        footnoteIdToNumber: Map<String, String>
    ) {
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val elem = child as Element
            when (localName(elem)) {
                "r" -> {
                    val runStart = textBuilder.length
                    val style = extractRunStyle(elem)
                    collectParagraphRuns(
                        elem, textBuilder, runSpans, imageHtmls, fnPositions,
                        relsMap, mediaEntries, footnoteIdToNumber
                    )
                    val runEnd = textBuilder.length
                    if (runEnd > runStart && (style.bold || style.italic || style.underline || style.strike || style.colorHex != null || style.vertAlign != null)) {
                        runSpans.add(style.copy(start = runStart, end = runEnd))
                    }
                }
                "t" -> textBuilder.append(elem.textContent)
                "tab", "br", "cr" -> textBuilder.append(" ")
                "blip" -> {
                    val rId = getAttr(elem, "embed")
                    val target = rId?.let { relsMap[it] }
                    val mediaPath = target?.let { if (it.startsWith("word/")) it else "word/$it" }
                    val bytes = mediaPath?.let { mediaEntries[it] }
                    if (bytes != null) {
                        val mime = when {
                            mediaPath.endsWith(".png", true) -> "image/png"
                            mediaPath.endsWith(".gif", true) -> "image/gif"
                            else -> "image/jpeg"
                        }
                        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                        imageHtmls.add("<img src=\"data:$mime;base64,$b64\" />")
                    }
                }
                "footnoteReference" -> {
                    val id = getAttr(elem, "id")
                    val num = id?.let { footnoteIdToNumber["fn:$it"] }
                    if (num != null) fnPositions.add(textBuilder.length to num)
                }
                "endnoteReference" -> {
                    val id = getAttr(elem, "id")
                    val num = id?.let { footnoteIdToNumber["en:$it"] }
                    if (num != null) fnPositions.add(textBuilder.length to num)
                }
                "pPr", "rPr" -> Unit
                else -> collectParagraphRuns(
                    child, textBuilder, runSpans, imageHtmls, fnPositions,
                    relsMap, mediaEntries, footnoteIdToNumber
                )
            }
        }
    }

    private fun extractRunStyle(rElem: Element): RunSpan {
        val rPr = findFirstChildByLocalName(rElem, "rPr") ?: return RunSpan(0, 0)
        var bold = false
        var italic = false
        var underline = false
        var strike = false
        var colorHex: String? = null
        var vertAlign: String? = null

        val children = rPr.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val el = child as Element
            when (localName(el)) {
                "b" -> bold = getAttr(el, "val") != "0" && getAttr(el, "val")?.lowercase() != "false"
                "i" -> italic = getAttr(el, "val") != "0" && getAttr(el, "val")?.lowercase() != "false"
                "u" -> underline = getAttr(el, "val")?.lowercase() != "none"
                "strike" -> strike = getAttr(el, "val") != "0" && getAttr(el, "val")?.lowercase() != "false"
                "color" -> {
                    val v = getAttr(el, "val")?.trim()
                    if (!v.isNullOrEmpty() && v.lowercase() != "auto" && v.matches(Regex("[0-9A-Fa-f]{6}"))) {
                        // 검정/흰색 고정 색상은 다크/라이트 테마 가독성을 위해 생략
                        if (v.uppercase() !in setOf("000000", "FFFFFF")) {
                            colorHex = v
                        }
                    }
                }
                "vertAlign" -> vertAlign = getAttr(el, "val")?.lowercase()
            }
        }
        return RunSpan(0, 0, bold, italic, underline, strike, colorHex, null, vertAlign)
    }

    private fun extractParagraphAlignCss(pElem: Element): String {
        val pPr = findFirstChildByLocalName(pElem, "pPr") ?: return ""
        val jc = findFirstChildByLocalName(pPr, "jc") ?: return ""
        return when (getAttr(jc, "val")?.lowercase()) {
            "center" -> "text-align:center;"
            "right", "end" -> "text-align:right;"
            "both", "justify" -> "text-align:justify;"
            else -> ""
        }
    }

    private fun extractGridSpan(tcElem: Element): Int {
        val tcPr = findFirstChildByLocalName(tcElem, "tcPr") ?: return 1
        val gridSpan = findFirstChildByLocalName(tcPr, "gridSpan") ?: return 1
        return getAttr(gridSpan, "val")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
    }

    private fun parseRels(bytes: ByteArray): Map<String, String> {
        val doc = parseXml(bytes)
        val map = mutableMapOf<String, String>()
        val nodes = doc.getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            if (localName(elem) != "Relationship") continue
            val id = getAttr(elem, "Id") ?: continue
            val target = getAttr(elem, "Target") ?: continue
            map[id] = target
        }
        return map
    }

    private fun findFirstChildByLocalName(parent: Element, name: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType == Node.ELEMENT_NODE && localName(child as Element) == name) {
                return child
            }
        }
        return null
    }

    private fun parseXml(bytes: ByteArray): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun localName(elem: Element): String {
        val name = elem.tagName
        val idx = name.indexOf(':')
        return if (idx >= 0) name.substring(idx + 1) else name
    }

    private fun getAttr(elem: Element, localAttrName: String): String? {
        val attrs = elem.attributes
        for (i in 0 until attrs.length) {
            val attr = attrs.item(i)
            val name = attr.nodeName.substringAfter(':', attr.nodeName)
            if (name == localAttrName) return attr.nodeValue
        }
        return null
    }

    private fun escapeHtml(s: String): String {
        return s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }
}
