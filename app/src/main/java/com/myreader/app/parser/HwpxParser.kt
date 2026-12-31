package com.myreader.app.parser

import android.util.Base64
import com.myreader.app.model.DocumentFormat
import com.myreader.app.model.FootnoteItem
import com.myreader.app.model.FootnoteRef
import com.myreader.app.model.ParagraphBlock
import com.myreader.app.model.ParsedDocument
import com.myreader.app.model.TocEntry
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * 순수 ZIP + XML 기반 초경량 HWPX(한컴 한글 국가표준 OWPML) 파서 (+0KB, 외부 라이브러리 불필요).
 * - Contents/section*.xml 에서 본문 문단, 표, 인라인 각주/미주(hp:footNote, hp:endNote)를 오차 없이 추출
 * - DocxOriginalView(WebView)와 100% 호환되는 문장 <span> 바인딩 리치 HTML 생성
 */
object HwpxParser {

    fun parse(
        inputStream: InputStream,
        documentId: String,
        title: String,
        localFilePath: String? = null
    ): ParsedDocument {
        val sectionEntries = mutableMapOf<String, ByteArray>()
        val binDataEntries = mutableMapOf<String, ByteArray>()

        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name
                when {
                    name.startsWith("Contents/section", ignoreCase = true) &&
                        name.endsWith(".xml", ignoreCase = true) -> {
                        sectionEntries[name] = zis.readBytes()
                    }
                    name.startsWith("BinData/", ignoreCase = true) && !entry.isDirectory -> {
                        binDataEntries[name] = zis.readBytes()
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (sectionEntries.isEmpty()) {
            throw IllegalArgumentException("유효한 HWPX 파일이 아닙니다 (Contents/section*.xml 없음).")
        }

        val sortedSections = sectionEntries.entries.sortedBy { (name, _) ->
            Regex("(\\d+)").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        }

        val paragraphs = mutableListOf<ParagraphBlock>()
        val toc = mutableListOf<TocEntry>()
        val footnotes = linkedMapOf<String, FootnoteItem>()
        val htmlBody = StringBuilder()
        var nextFootnoteNum = 1
        var inReferenceSection = false

        for ((_, xmlBytes) in sortedSections) {
            val doc = parseXml(xmlBytes)
            val root = doc.documentElement ?: continue
            val children = root.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child.nodeType != Node.ELEMENT_NODE) continue
                val elem = child as Element
                when (localName(elem)) {
                    "p" -> {
                        processParagraphElement(
                            pElem = elem,
                            inTable = false,
                            paragraphs = paragraphs,
                            toc = toc,
                            footnotes = footnotes,
                            htmlBody = htmlBody,
                            binDataEntries = binDataEntries,
                            nextFootnoteNumProvider = { (nextFootnoteNum++).toString() },
                            inReferenceSectionRef = { inReferenceSection },
                            setInReferenceSection = { inReferenceSection = true }
                        )
                    }
                    "tbl" -> {
                        processTableElement(
                            tblElem = elem,
                            paragraphs = paragraphs,
                            toc = toc,
                            footnotes = footnotes,
                            htmlBody = htmlBody,
                            binDataEntries = binDataEntries,
                            nextFootnoteNumProvider = { (nextFootnoteNum++).toString() },
                            inReferenceSectionRef = { inReferenceSection },
                            setInReferenceSection = { inReferenceSection = true }
                        )
                    }
                }
            }
        }

        val richHtml = wrapHtmlDocument(htmlBody.toString())

        return ParsedDocument(
            id = documentId,
            title = title,
            format = DocumentFormat.HWPX,
            localFilePath = localFilePath,
            paragraphs = paragraphs,
            footnotes = footnotes,
            toc = toc,
            pageCount = 1,
            richHtml = richHtml
        )
    }

    private fun processParagraphElement(
        pElem: Element,
        inTable: Boolean,
        paragraphs: MutableList<ParagraphBlock>,
        toc: MutableList<TocEntry>,
        footnotes: LinkedHashMap<String, FootnoteItem>,
        htmlBody: StringBuilder,
        binDataEntries: Map<String, ByteArray>,
        nextFootnoteNumProvider: () -> String,
        inReferenceSectionRef: () -> Boolean,
        setInReferenceSection: () -> Unit
    ) {
        // 문단 내부에 중첩된 표(hp:tbl)가 있으면 별도로 처리
        val nestedTables = mutableListOf<Element>()
        val textBuilder = StringBuilder()
        val footnoteRefs = mutableListOf<FootnoteRef>()
        val imageHtmls = mutableListOf<String>()

        collectParagraphNodes(
            node = pElem,
            textBuilder = textBuilder,
            footnoteRefs = footnoteRefs,
            footnotes = footnotes,
            nestedTables = nestedTables,
            imageHtmls = imageHtmls,
            binDataEntries = binDataEntries,
            nextFootnoteNumProvider = nextFootnoteNumProvider
        )

        val cleanedText = textBuilder.toString()
            .replace(Regex("[ \\t\\x0B\\f\\r]+"), " ")
            .trim()

        if (cleanedText.isNotEmpty()) {
            val headingLevel = if (inTable) 0 else HeadingDetector.detectHeadingLevel(cleanedText)
            val isHeading = headingLevel > 0
            if (!inTable && HeadingDetector.isReferenceHeading(cleanedText)) {
                setInReferenceSection()
            }

            val pIdx = paragraphs.size
            val block = ParagraphBlock(
                index = pIdx,
                text = cleanedText,
                isHeading = isHeading,
                headingLevel = headingLevel,
                footnoteRefs = footnoteRefs,
                isReferenceSection = inReferenceSectionRef(),
                isTableContent = inTable
            )
            paragraphs.add(block)

            if (isHeading) {
                toc.add(
                    TocEntry(
                        title = cleanedText.take(80),
                        level = headingLevel,
                        paragraphIndex = pIdx
                    )
                )
            }

            val tag = when {
                isHeading && headingLevel == 1 -> "h1"
                isHeading && headingLevel == 2 -> "h2"
                isHeading -> "h3"
                else -> "p"
            }
            val spans = if (isHeading) {
                listOf(SpeechQueueBuilder.SentenceSpan(cleanedText, 0, cleanedText.length))
            } else {
                SpeechQueueBuilder.splitSentences(cleanedText)
            }

            htmlBody.append("<$tag>")
            if (spans.isEmpty()) {
                htmlBody.append(escapeHtml(cleanedText))
            } else {
                spans.forEachIndexed { sIdx, span ->
                    val s = span.startOffset.coerceIn(0, cleanedText.length)
                    val e = span.endOffset.coerceIn(s, cleanedText.length)
                    val slice = cleanedText.substring(s, e)
                    htmlBody.append("<span class=\"seg\" data-p=\"$pIdx\" data-s=\"$sIdx\">")
                    htmlBody.append(escapeHtml(slice))
                    val refsInSent = footnoteRefs.filter { it.charOffset in s..e }
                    for (ref in refsInSent) {
                        htmlBody.append("<sup class=\"fn-ref\" data-fn=\"${ref.number}\">${ref.number}</sup>")
                    }
                    htmlBody.append("</span> ")
                }
            }
            for (img in imageHtmls) htmlBody.append(img)
            htmlBody.append("</$tag>\n")
        } else if (imageHtmls.isNotEmpty()) {
            htmlBody.append("<p>").append(imageHtmls.joinToString("")).append("</p>\n")
        }

        for (tbl in nestedTables) {
            processTableElement(
                tblElem = tbl,
                paragraphs = paragraphs,
                toc = toc,
                footnotes = footnotes,
                htmlBody = htmlBody,
                binDataEntries = binDataEntries,
                nextFootnoteNumProvider = nextFootnoteNumProvider,
                inReferenceSectionRef = inReferenceSectionRef,
                setInReferenceSection = setInReferenceSection
            )
        }
    }

    private fun processTableElement(
        tblElem: Element,
        paragraphs: MutableList<ParagraphBlock>,
        toc: MutableList<TocEntry>,
        footnotes: LinkedHashMap<String, FootnoteItem>,
        htmlBody: StringBuilder,
        binDataEntries: Map<String, ByteArray>,
        nextFootnoteNumProvider: () -> String,
        inReferenceSectionRef: () -> Boolean,
        setInReferenceSection: () -> Unit
    ) {
        htmlBody.append("<table>\n")
        val rows = tblElem.childNodes
        for (i in 0 until rows.length) {
            val rNode = rows.item(i)
            if (rNode.nodeType != Node.ELEMENT_NODE) continue
            val rElem = rNode as Element
            if (localName(rElem) != "tr") continue
            htmlBody.append("<tr>")
            val cells = rElem.childNodes
            for (j in 0 until cells.length) {
                val cNode = cells.item(j)
                if (cNode.nodeType != Node.ELEMENT_NODE) continue
                val cElem = cNode as Element
                if (localName(cElem) != "tc") continue
                htmlBody.append("<td>")
                val pNodes = cElem.getElementsByTagName("*")
                for (k in 0 until pNodes.length) {
                    val pNode = pNodes.item(k)
                    if (pNode.nodeType != Node.ELEMENT_NODE) continue
                    val pElem = pNode as Element
                    if (localName(pElem) == "p" && isDirectCellParagraph(pElem, cElem)) {
                        processParagraphElement(
                            pElem = pElem,
                            inTable = true,
                            paragraphs = paragraphs,
                            toc = toc,
                            footnotes = footnotes,
                            htmlBody = htmlBody,
                            binDataEntries = binDataEntries,
                            nextFootnoteNumProvider = nextFootnoteNumProvider,
                            inReferenceSectionRef = inReferenceSectionRef,
                            setInReferenceSection = setInReferenceSection
                        )
                    }
                }
                htmlBody.append("</td>")
            }
            htmlBody.append("</tr>\n")
        }
        htmlBody.append("</table>\n")
    }

    private fun isDirectCellParagraph(pElem: Element, cellElem: Element): Boolean {
        var cur: Node? = pElem.parentNode
        while (cur != null && cur !== cellElem) {
            if (cur.nodeType == Node.ELEMENT_NODE) {
                val n = localName(cur as Element)
                if (n == "tbl" || n == "footNote" || n == "endNote") return false
            }
            cur = cur.parentNode
        }
        return cur === cellElem
    }

    private fun collectParagraphNodes(
        node: Node,
        textBuilder: StringBuilder,
        footnoteRefs: MutableList<FootnoteRef>,
        footnotes: LinkedHashMap<String, FootnoteItem>,
        nestedTables: MutableList<Element>,
        imageHtmls: MutableList<String>,
        binDataEntries: Map<String, ByteArray>,
        nextFootnoteNumProvider: () -> String
    ) {
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val elem = child as Element
            when (localName(elem)) {
                "t" -> textBuilder.append(elem.textContent)
                "tab", "lineBreak" -> textBuilder.append(" ")
                "tbl" -> nestedTables.add(elem)
                "footNote", "endNote" -> {
                    val noteSb = StringBuilder()
                    collectPlainNoteText(elem, noteSb)
                    val noteText = noteSb.toString().replace(Regex("\\s+"), " ").trim()
                    if (noteText.isNotEmpty()) {
                        val displayNum = nextFootnoteNumProvider()
                        footnotes[displayNum] = FootnoteItem(number = displayNum, text = noteText)
                        footnoteRefs.add(FootnoteRef(number = displayNum, charOffset = textBuilder.length))
                    }
                }
                "img" -> {
                    val binItemId = getAttr(elem, "binaryItemIDRef")
                    if (!binItemId.isNullOrBlank()) {
                        val matched = binDataEntries.entries.firstOrNull { (k, _) ->
                            k.substringAfterLast('/').substringBeforeLast('.').equals(binItemId, ignoreCase = true)
                        }
                        if (matched != null) {
                            val mime = when {
                                matched.key.endsWith(".png", true) -> "image/png"
                                matched.key.endsWith(".gif", true) -> "image/gif"
                                else -> "image/jpeg"
                            }
                            val b64 = Base64.encodeToString(matched.value, Base64.NO_WRAP)
                            imageHtmls.add("<img src=\"data:$mime;base64,$b64\" />")
                        }
                    }
                }
                else -> collectParagraphNodes(
                    child, textBuilder, footnoteRefs, footnotes,
                    nestedTables, imageHtmls, binDataEntries, nextFootnoteNumProvider
                )
            }
        }
    }

    private fun collectPlainNoteText(node: Node, sb: StringBuilder) {
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val elem = child as Element
            when (localName(elem)) {
                "t" -> sb.append(elem.textContent)
                "tab", "lineBreak" -> sb.append(" ")
                "p" -> {
                    if (sb.isNotEmpty() && !sb.endsWith(" ")) sb.append(" ")
                    collectPlainNoteText(elem, sb)
                }
                else -> collectPlainNoteText(elem, sb)
            }
        }
    }

    private fun wrapHtmlDocument(bodyHtml: String): String {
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
              table { width: 100%; border-collapse: collapse; margin: 12px 0; font-size: 0.92em; }
              th, td { border: 1px solid var(--border); padding: 6px 8px; vertical-align: top; }
              td p:last-child { margin-bottom: 0; }
              img { max-width: 100%; height: auto; display: block; margin: 8px auto; border-radius: 4px; }
              .seg { border-radius: 3px; transition: background-color 0.15s ease; }
              .seg.active { background-color: var(--active-hl) !important; }
              .fn-ref { color: var(--accent); font-weight: 600; cursor: pointer; padding: 0 2px; }
            </style>
            </head>
            <body>
            $bodyHtml
            <script>
              let activeEl = null;
              function setActiveSegment(p, s) {
                if (activeEl) { activeEl.classList.remove('active'); activeEl = null; }
                const el = document.querySelector('.seg[data-p="' + p + '"][data-s="' + s + '"]');
                if (el) {
                  el.classList.add('active');
                  activeEl = el;
                  el.scrollIntoView({ behavior: 'smooth', block: 'center' });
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
