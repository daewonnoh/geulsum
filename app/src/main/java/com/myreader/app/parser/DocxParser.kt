package com.myreader.app.parser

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
 * 순수 ZIP + XML 기반 초경량 DOCX 파서.
 * word/document.xml, word/footnotes.xml, word/endnotes.xml을 직접 읽어
 * 본문 문단, 목차 헤딩, 참고문헌 경계, 그리고 각주/미주 참조를 1:1로 매핑합니다.
 */
object DocxParser {

    fun parse(
        inputStream: InputStream,
        documentId: String,
        title: String,
        localFilePath: String? = null
    ): ParsedDocument {
        val entries = mutableMapOf<String, ByteArray>()
        val mediaEntries = mutableMapOf<String, ByteArray>()
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name
                when {
                    name == "word/document.xml" ||
                        name == "word/footnotes.xml" ||
                        name == "word/endnotes.xml" ||
                        name == "word/_rels/document.xml.rels" -> {
                        entries[name] = zis.readBytes()
                    }
                    name.startsWith("word/media/") && !entry.isDirectory -> {
                        mediaEntries[name] = zis.readBytes()
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val documentBytes = entries["word/document.xml"]
            ?: throw IllegalArgumentException("유효한 DOCX 파일이 아닙니다 (word/document.xml 없음).")

        val rawFootnotes = entries["word/footnotes.xml"]?.let { parseNotesXml(it, "footnote") } ?: emptyMap()
        val rawEndnotes = entries["word/endnotes.xml"]?.let { parseNotesXml(it, "endnote") } ?: emptyMap()

        val doc = parseXml(documentBytes)
        val paragraphs = mutableListOf<ParagraphBlock>()
        val toc = mutableListOf<TocEntry>()
        val mappedFootnotes = linkedMapOf<String, FootnoteItem>()

        // 내부 w:id -> 화면 표시용 1, 2, 3... 순번 매핑
        val noteIdToDisplayNumber = mutableMapOf<String, String>()
        var nextDisplayNumber = 1
        var inReferenceSection = false

        val bodyNodes = doc.getElementsByTagName("*")
        for (i in 0 until bodyNodes.length) {
            val node = bodyNodes.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            if (localName(elem) != "p") continue

            // 표 안의 중첩 문단이 아닌 최상위 또는 일반 문단 모두 포함하되, 중복 방지
            val headingLevel = detectDocxHeadingLevel(elem)
            val textBuilder = StringBuilder()
            val footnoteRefs = mutableListOf<FootnoteRef>()

            collectParagraphContent(
                node = elem,
                textBuilder = textBuilder,
                footnoteRefs = footnoteRefs,
                rawFootnotes = rawFootnotes,
                rawEndnotes = rawEndnotes,
                resolveDisplayNumber = { key, rawText ->
                    noteIdToDisplayNumber.getOrPut(key) {
                        val displayNum = nextDisplayNumber.toString()
                        nextDisplayNumber++
                        mappedFootnotes[displayNum] = FootnoteItem(
                            number = displayNum,
                            text = rawText
                        )
                        displayNum
                    }
                }
            )

            val cleanedText = textBuilder.toString()
                .replace(Regex("[ \\t\\x0B\\f\\r]+"), " ")
                .trim()

            if (cleanedText.isBlank()) continue

            val heuristicHeading = if (headingLevel > 0) headingLevel else HeadingDetector.detectHeadingLevel(cleanedText)
            val isHeading = heuristicHeading > 0

            if (HeadingDetector.isReferenceHeading(cleanedText)) {
                inReferenceSection = true
            }

            val pIndex = paragraphs.size
            val inTable = isInsideTable(elem)
            paragraphs.add(
                ParagraphBlock(
                    index = pIndex,
                    text = cleanedText,
                    isHeading = isHeading,
                    headingLevel = heuristicHeading,
                    footnoteRefs = footnoteRefs,
                    isReferenceSection = inReferenceSection,
                    isTableContent = inTable
                )
            )

            if (isHeading) {
                toc.add(
                    TocEntry(
                        title = cleanedText.take(80),
                        level = heuristicHeading,
                        paragraphIndex = pIndex
                    )
                )
            }
        }

        val richHtml = runCatching {
            DocxHtmlBuilder.buildHtml(
                documentBytes = documentBytes,
                relsBytes = entries["word/_rels/document.xml.rels"],
                mediaEntries = mediaEntries,
                paragraphs = paragraphs,
                footnoteIdToNumber = noteIdToDisplayNumber
            )
        }.getOrNull()

        return ParsedDocument(
            id = documentId,
            title = title,
            format = DocumentFormat.DOCX,
            localFilePath = localFilePath,
            paragraphs = paragraphs,
            footnotes = mappedFootnotes,
            toc = toc,
            pageCount = 1,
            richHtml = richHtml
        )
    }

    private fun parseNotesXml(bytes: ByteArray, noteTag: String): Map<String, String> {
        val doc = parseXml(bytes)
        val result = mutableMapOf<String, String>()
        val nodes = doc.getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            if (localName(elem) != noteTag) continue

            val type = getAttr(elem, "type")
            if (type == "separator" || type == "continuationSeparator" || type == "continuationNotice") {
                continue
            }

            val id = getAttr(elem, "id") ?: continue
            val numericId = id.toIntOrNull()
            if (numericId != null && numericId <= 0) continue

            val sb = StringBuilder()
            collectPlainText(elem, sb)
            val noteText = sb.toString()
                .replace(Regex("\\s+"), " ")
                .trim()
            if (noteText.isNotEmpty()) {
                result[id] = noteText
            }
        }
        return result
    }

    private fun collectParagraphContent(
        node: Node,
        textBuilder: StringBuilder,
        footnoteRefs: MutableList<FootnoteRef>,
        rawFootnotes: Map<String, String>,
        rawEndnotes: Map<String, String>,
        resolveDisplayNumber: (key: String, rawText: String) -> String
    ) {
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val elem = child as Element
            when (localName(elem)) {
                "t" -> textBuilder.append(elem.textContent)
                "tab" -> textBuilder.append(" ")
                "br", "cr" -> textBuilder.append(" ")
                "footnoteReference" -> {
                    val rawId = getAttr(elem, "id")
                    val rawText = rawId?.let { rawFootnotes[it] }
                    if (rawId != null && rawText != null) {
                        val displayNum = resolveDisplayNumber("fn:$rawId", rawText)
                        footnoteRefs.add(
                            FootnoteRef(
                                number = displayNum,
                                charOffset = textBuilder.length
                            )
                        )
                    }
                }
                "endnoteReference" -> {
                    val rawId = getAttr(elem, "id")
                    val rawText = rawId?.let { rawEndnotes[it] }
                    if (rawId != null && rawText != null) {
                        val displayNum = resolveDisplayNumber("en:$rawId", rawText)
                        footnoteRefs.add(
                            FootnoteRef(
                                number = displayNum,
                                charOffset = textBuilder.length
                            )
                        )
                    }
                }
                "pPr", "rPr" -> Unit // 스타일 프로퍼티 제외
                else -> collectParagraphContent(
                    child,
                    textBuilder,
                    footnoteRefs,
                    rawFootnotes,
                    rawEndnotes,
                    resolveDisplayNumber
                )
            }
        }
    }

    private fun collectPlainText(node: Node, sb: StringBuilder) {
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val elem = child as Element
            when (localName(elem)) {
                "t" -> sb.append(elem.textContent)
                "tab", "br", "cr" -> sb.append(" ")
                "p" -> {
                    if (sb.isNotEmpty() && !sb.endsWith(" ")) sb.append(" ")
                    collectPlainText(elem, sb)
                }
                "footnoteRef", "endnoteRef", "pPr", "rPr" -> Unit
                else -> collectPlainText(elem, sb)
            }
        }
    }

    private fun detectDocxHeadingLevel(pElem: Element): Int {
        val children = pElem.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val elem = child as Element
            if (localName(elem) == "pPr") {
                val pPrChildren = elem.childNodes
                for (j in 0 until pPrChildren.length) {
                    val prop = pPrChildren.item(j)
                    if (prop.nodeType != Node.ELEMENT_NODE) continue
                    val propElem = prop as Element
                    if (localName(propElem) == "pStyle") {
                        val styleVal = getAttr(propElem, "val") ?: return 0
                        val lower = styleVal.lowercase()
                        if (lower.startsWith("heading") || lower.startsWith("제목") || lower.startsWith("title")) {
                            val digit = styleVal.filter { it.isDigit() }.toIntOrNull()
                            return (digit ?: 1).coerceIn(1, 3)
                        }
                    }
                }
            }
        }
        return 0
    }

    private fun isInsideTable(elem: Element): Boolean {
        var parent: Node? = elem.parentNode
        while (parent != null) {
            if (parent.nodeType == Node.ELEMENT_NODE && localName(parent as Element) == "tbl") {
                return true
            }
            parent = parent.parentNode
        }
        return false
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
            val name = attr.nodeName
            val stripped = name.substringAfter(':', name)
            if (stripped == localAttrName) return attr.nodeValue
        }
        return null
    }
}
