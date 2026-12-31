package com.myreader.app.parser

import com.myreader.app.model.DocumentFormat
import com.myreader.app.model.FootnoteItem
import com.myreader.app.model.FootnoteRef
import com.myreader.app.model.ParagraphBlock
import com.myreader.app.model.ParsedDocument
import com.myreader.app.model.TocEntry
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import java.io.InputStream
import java.net.URLDecoder
import java.util.Base64
import java.util.zip.ZipInputStream

/**
 * jsoup 기반 경량 EPUB 2/3 파서.
 * - DRM(META-INF/encryption.xml 본문 암호화) 사전 감지 및 친절한 오류 안내
 * - container.xml → OPF(dc:title, manifest, spine) 읽기 순서 파싱
 * - EPUB 3 각주(<aside epub:type="footnote"> / role="doc-footnote") 및 앵커 참조 연동
 * - DocxOriginalView(WebView)와 100% 호환되는 문장 <span> 바인딩 리치 HTML 생성
 */
object EpubParser {

    private const val MAX_SINGLE_ENTRY_BYTES = 12 * 1024 * 1024 // 12MB
    private const val MAX_TOTAL_TEXT_BYTES = 40 * 1024 * 1024 // 40MB
    private const val MAX_SINGLE_IMAGE_BYTES = 512 * 1024 // 512KB
    private const val MAX_TOTAL_IMAGE_BYTES = 4 * 1024 * 1024 // 4MB

    private val FONT_OBFUSCATION_ALGORITHMS = setOf(
        "http://www.idpf.org/2008/embedding",
        "http://ns.adobe.com/pdf/enc#RC"
    )

    private val BLOCK_TAGS = setOf(
        "h1", "h2", "h3", "h4", "h5", "h6", "p", "blockquote", "li", "pre"
    )

    fun parse(
        inputStream: InputStream,
        documentId: String,
        title: String,
        localFilePath: String? = null
    ): ParsedDocument {
        val entries = linkedMapOf<String, ByteArray>()
        var totalTextBytes = 0L

        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val normPath = normalizeZipPath(entry.name)
                    val lower = normPath.lowercase()
                    val isMetaOrText = lower.endsWith(".xml") ||
                        lower.endsWith(".opf") ||
                        lower.endsWith(".ncx") ||
                        lower.endsWith(".xhtml") ||
                        lower.endsWith(".html") ||
                        lower.endsWith(".htm")
                    val isImage = lower.endsWith(".jpg") ||
                        lower.endsWith(".jpeg") ||
                        lower.endsWith(".png") ||
                        lower.endsWith(".webp") ||
                        lower.endsWith(".gif")

                    if (isMetaOrText || isImage) {
                        val bytes = readCapped(zis, if (isImage) MAX_SINGLE_IMAGE_BYTES else MAX_SINGLE_ENTRY_BYTES)
                        if (bytes != null) {
                            if (isMetaOrText) {
                                totalTextBytes += bytes.size
                                if (totalTextBytes > MAX_TOTAL_TEXT_BYTES) {
                                    throw IllegalArgumentException("EPUB 문서 크기가 지원 한도를 초과합니다.")
                                }
                            }
                            entries[normPath] = bytes
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (entries.isEmpty()) {
            throw IllegalArgumentException("유효한 EPUB 파일이 아닙니다 (내부 파일 없음).")
        }

        // 1. DRM 감지 (폰트 난독화는 허용, 본문 암호화만 차단)
        entries.entries.firstOrNull { it.key.equals("META-INF/encryption.xml", ignoreCase = true) }?.let { (_, encBytes) ->
            if (isDrmEncrypted(encBytes)) {
                throw IllegalArgumentException(
                    "DRM(복제 방지)으로 보호된 상용 전자책은 열 수 없습니다. DRM 없는 표준 EPUB 파일을 불러와 주세요."
                )
            }
        }

        // 2. OPF 경로 탐색
        val opfPath = findOpfPath(entries)
            ?: throw IllegalArgumentException("유효한 EPUB 파일이 아닙니다 (OPF 패키지 파일 없음).")
        val opfBytes = entries[opfPath]
            ?: entries.entries.firstOrNull { it.key.equals(opfPath, ignoreCase = true) }?.value
            ?: throw IllegalArgumentException("EPUB 패키지 파일($opfPath)을 읽을 수 없습니다.")
        val opfDir = opfPath.substringBeforeLast('/', "")

        val opfDoc = Jsoup.parse(opfBytes.toString(Charsets.UTF_8), "", Parser.xmlParser())

        val opfTitle = opfDoc.select("dc\\:title, title").firstOrNull()?.text()?.trim().orEmpty()
        val resolvedTitle = title.ifBlank { opfTitle.ifBlank { "전자책" } }

        // manifest: id -> Pair(fullZipPath, mediaType/properties)
        data class ManifestItem(val id: String, val path: String, val mediaType: String, val properties: String)
        val manifest = linkedMapOf<String, ManifestItem>()
        for (item in opfDoc.select("manifest > item")) {
            val id = item.attr("id").trim()
            val hrefRaw = item.attr("href").trim()
            if (id.isEmpty() || hrefRaw.isEmpty()) continue
            val fullPath = resolveRelativePath(opfDir, hrefRaw)
            val mediaType = item.attr("media-type").lowercase().trim()
            val props = item.attr("properties").lowercase().trim()
            manifest[id] = ManifestItem(id, fullPath, mediaType, props)
        }

        // spine 순서대로 본문 챕터 수집
        val spinePaths = mutableListOf<String>()
        for (itemRef in opfDoc.select("spine > itemref")) {
            val idRef = itemRef.attr("idref").trim()
            val linear = itemRef.attr("linear").lowercase().trim()
            if (linear == "no") continue
            val m = manifest[idRef] ?: continue
            if (m.properties.contains("nav")) continue
            val lowerPath = m.path.lowercase()
            if (m.mediaType.contains("html") || lowerPath.endsWith(".xhtml") || lowerPath.endsWith(".html") || lowerPath.endsWith(".htm")) {
                if (findEntryBytes(entries, m.path) != null) {
                    spinePaths.add(m.path)
                }
            }
        }

        if (spinePaths.isEmpty()) {
            // 폴백: 확장자 기준 정렬
            spinePaths.addAll(
                entries.keys
                    .filter { k ->
                        val l = k.lowercase()
                        (l.endsWith(".xhtml") || l.endsWith(".html") || l.endsWith(".htm")) && !l.contains("nav.")
                    }
                    .sorted()
            )
        }

        if (spinePaths.isEmpty()) {
            throw IllegalArgumentException("EPUB 파일 안에서 본문 챕터(XHTML/HTML)를 찾을 수 없습니다.")
        }

        // 3. 각주 본문 사전 수집 (EPUB 3 aside / doc-footnote / doc-endnote)
        val rawFootnotesByKey = linkedMapOf<String, String>()
        val chapterDocs = spinePaths.mapNotNull { path ->
            val bytes = findEntryBytes(entries, path) ?: return@mapNotNull null
            val html = bytes.toString(Charsets.UTF_8)
            val doc = Jsoup.parse(html)
            // 각주 요소 수집
            for (el in doc.select("aside, div, li, p")) {
                if (isFootnoteContainer(el)) {
                    val fid = el.id().trim()
                    val fText = el.text().replace(Regex("\\s+"), " ").trim()
                    if (fid.isNotEmpty() && fText.isNotEmpty()) {
                        rawFootnotesByKey["$path#$fid"] = fText
                        rawFootnotesByKey["#$fid"] = fText
                    }
                }
            }
            path to doc
        }

        val paragraphs = mutableListOf<ParagraphBlock>()
        val toc = mutableListOf<TocEntry>()
        val mappedFootnotes = linkedMapOf<String, FootnoteItem>()
        val footnoteKeyToNumber = mutableMapOf<String, String>()
        var nextFootnoteNum = 1
        var inReferenceSection = false
        var embeddedImageBytes = 0L
        val htmlBody = StringBuilder()

        fun registerFootnote(chapterPath: String, href: String, fallbackLabel: String?): String? {
            val cleanHref = href.trim()
            if (cleanHref.isEmpty()) return null
            val resolvedKey = if (cleanHref.startsWith("#")) {
                "$chapterPath$cleanHref"
            } else {
                val (relFile, frag) = cleanHref.split("#", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                if (frag.isEmpty()) return null
                val targetPath = resolveRelativePath(chapterPath.substringBeforeLast('/', ""), relFile)
                "$targetPath#$frag"
            }
            footnoteKeyToNumber[resolvedKey]?.let { return it }

            val fragOnly = "#" + resolvedKey.substringAfter('#', "")
            val rawText = rawFootnotesByKey[resolvedKey] ?: rawFootnotesByKey[fragOnly] ?: return null
            val displayNum = nextFootnoteNum++.toString()
            val cleanedText = rawText
                .replace(Regex("^\\[?\\s*${Regex.escape(fallbackLabel.orEmpty())}\\s*\\]?\\s*"), "")
                .trim()
                .ifBlank { rawText }
            footnoteKeyToNumber[resolvedKey] = displayNum
            mappedFootnotes[displayNum] = FootnoteItem(number = displayNum, text = cleanedText)
            return displayNum
        }

        for ((chapterIdx, pair) in chapterDocs.withIndex()) {
            val (chapterPath, doc) = pair
            val chapterDir = chapterPath.substringBeforeLast('/', "")
            val body = doc.body() ?: continue

            if (chapterIdx > 0) {
                htmlBody.append("<hr class=\"epub-chapter-break\" />")
            }

            // 본문에서 각주 컨테이너 제외 후 블록 요소 순회
            val blocks = collectBlocks(body)
            for (block in blocks) {
                val tag = block.tagName().lowercase()

                // 단독 이미지 블록
                if (tag == "img") {
                    val imgHtml = buildImageTag(block, chapterDir, entries, embeddedImageBytes)
                    if (imgHtml != null) {
                        htmlBody.append("<p class=\"img-block\">").append(imgHtml.first).append("</p>")
                        embeddedImageBytes += imgHtml.second
                    }
                    continue
                }

                // 블록 내부 이미지 먼저 추출 (본문과 함께 표시)
                val inlineImages = block.select("img").mapNotNull { imgEl ->
                    buildImageTag(imgEl, chapterDir, entries, embeddedImageBytes)?.also {
                        embeddedImageBytes += it.second
                    }?.first
                }

                val textBuilder = StringBuilder()
                val fnRefs = mutableListOf<FootnoteRef>()

                extractNodeTextAndFootnotes(
                    node = block,
                    chapterPath = chapterPath,
                    textBuilder = textBuilder,
                    fnRefs = fnRefs,
                    registerFootnote = ::registerFootnote
                )

                val cleanedText = textBuilder.toString()
                    .replace(Regex("[ \\t\\u00A0]+"), " ")
                    .replace(Regex("\\n{2,}"), " ")
                    .trim()

                if (cleanedText.isEmpty()) {
                    for (img in inlineImages) {
                        htmlBody.append("<p class=\"img-block\">").append(img).append("</p>")
                    }
                    continue
                }

                val headingLevel = when (tag) {
                    "h1" -> 1
                    "h2" -> 2
                    "h3", "h4", "h5", "h6" -> 3
                    else -> HeadingDetector.detectHeadingLevel(cleanedText)
                }

                if (HeadingDetector.isReferenceHeading(cleanedText)) {
                    inReferenceSection = true
                }

                val paraIdx = paragraphs.size
                val isHeading = headingLevel > 0
                paragraphs.add(
                    ParagraphBlock(
                        index = paraIdx,
                        text = cleanedText,
                        isHeading = isHeading,
                        headingLevel = headingLevel,
                        isReferenceSection = inReferenceSection,
                        footnoteRefs = fnRefs
                    )
                )

                if (isHeading) {
                    toc.add(TocEntry(title = cleanedText, paragraphIndex = paraIdx, level = headingLevel))
                }

                // 리치 HTML 렌더링 (DocxOriginalView 호환 문장 <span> 바인딩)
                val htmlTag = when {
                    headingLevel == 1 -> "h1"
                    headingLevel == 2 -> "h2"
                    headingLevel >= 3 -> "h3"
                    tag == "blockquote" -> "blockquote"
                    tag == "li" -> "p"
                    else -> "p"
                }
                val cssClass = when {
                    tag == "blockquote" -> " class=\"epub-quote\""
                    tag == "li" -> " class=\"epub-li\""
                    else -> ""
                }
                htmlBody.append("<").append(htmlTag).append(cssClass).append(">")
                if (tag == "li") htmlBody.append("• ")
                val spans = if (isHeading) {
                    listOf(SpeechQueueBuilder.SentenceSpan(cleanedText, 0, cleanedText.length))
                } else {
                    SpeechQueueBuilder.splitSentences(cleanedText)
                }
                for (i in spans.indices) {
                    val sp = spans[i]
                    if (i > 0) htmlBody.append(' ')
                    htmlBody.append("<span class=\"seg\" data-p=\"")
                        .append(paraIdx)
                        .append("\" data-s=\"")
                        .append(i)
                        .append("\">")
                        .append(escapeHtml(sp.text))
                        .append("</span>")
                    // 문장 끝에 연결된 각주 칩 표시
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

                for (img in inlineImages) {
                    htmlBody.append("<p class=\"img-block\">").append(img).append("</p>")
                }
            }
        }

        if (paragraphs.isEmpty()) {
            throw IllegalArgumentException("EPUB 파일에서 읽을 수 있는 본문 텍스트를 추출하지 못했습니다.")
        }

        val fullHtml = wrapHtmlDocument(htmlBody.toString())

        return ParsedDocument(
            id = documentId,
            title = resolvedTitle,
            format = DocumentFormat.EPUB,
            localFilePath = localFilePath,
            pageCount = spinePaths.size,
            paragraphs = paragraphs,
            toc = toc,
            footnotes = mappedFootnotes,
            richHtml = fullHtml
        )
    }

    private fun isFootnoteContainer(el: Element): Boolean {
        val epubType = (el.attr("epub:type") + " " + el.attr("role")).lowercase()
        return epubType.contains("footnote") || epubType.contains("endnote") || epubType.contains("doc-footnote") || epubType.contains("doc-endnote")
    }

    private fun isInsideFootnoteContainer(el: Element): Boolean {
        var cur: Element? = el
        while (cur != null) {
            if (isFootnoteContainer(cur)) return true
            cur = cur.parent()
        }
        return false
    }

    private fun collectBlocks(root: Element): List<Element> {
        val out = mutableListOf<Element>()
        fun walk(el: Element) {
            if (isFootnoteContainer(el)) return
            val tag = el.tagName().lowercase()
            if (tag == "script" || tag == "style" || tag == "nav") return
            if (tag == "img") {
                out.add(el)
                return
            }
            if (tag in BLOCK_TAGS) {
                // 내부에 또 다른 블록 태그가 있는 경우(예: blockquote > p)는 자식으로 내려감
                val hasNestedBlock = el.children().any { child -> child.tagName().lowercase() in BLOCK_TAGS }
                if (hasNestedBlock) {
                    for (child in el.children()) walk(child)
                } else {
                    out.add(el)
                }
                return
            }
            for (child in el.children()) {
                walk(child)
            }
        }
        walk(root)
        return out
    }

    private fun extractNodeTextAndFootnotes(
        node: Node,
        chapterPath: String,
        textBuilder: StringBuilder,
        fnRefs: MutableList<FootnoteRef>,
        registerFootnote: (chapterPath: String, href: String, fallbackLabel: String?) -> String?
    ) {
        when (node) {
            is TextNode -> {
                textBuilder.append(node.text())
            }
            is Element -> {
                val tag = node.tagName().lowercase()
                if (tag == "script" || tag == "style") return
                if (tag == "br") {
                    if (textBuilder.isNotEmpty() && !textBuilder.last().isWhitespace()) {
                        textBuilder.append(' ')
                    }
                    return
                }
                if (tag == "a") {
                    val epubType = (node.attr("epub:type") + " " + node.attr("role")).lowercase()
                    val href = node.attr("href")
                    val isNoteRef = epubType.contains("noteref") ||
                        epubType.contains("doc-noteref") ||
                        (href.contains("#") && node.parent()?.tagName()?.lowercase() == "sup")
                    if (isNoteRef && href.isNotBlank()) {
                        val fnNum = registerFootnote(chapterPath, href, node.text().trim())
                        if (fnNum != null) {
                            fnRefs.add(FootnoteRef(number = fnNum, charOffset = textBuilder.length))
                            return
                        }
                    }
                }
                if (isFootnoteContainer(node)) return
                for (child in node.childNodes()) {
                    extractNodeTextAndFootnotes(child, chapterPath, textBuilder, fnRefs, registerFootnote)
                }
            }
        }
    }

    private fun buildImageTag(
        imgEl: Element,
        chapterDir: String,
        entries: Map<String, ByteArray>,
        embeddedSoFar: Long
    ): Pair<String, Long>? {
        if (embeddedSoFar >= MAX_TOTAL_IMAGE_BYTES) return null
        val src = imgEl.attr("src").ifBlank { imgEl.attr("xlink:href") }.trim()
        if (src.isEmpty() || src.startsWith("http://") || src.startsWith("https://") || src.startsWith("data:")) {
            return null
        }
        val path = resolveRelativePath(chapterDir, src)
        val bytes = findEntryBytes(entries, path) ?: return null
        if (bytes.size > MAX_SINGLE_IMAGE_BYTES || embeddedSoFar + bytes.size > MAX_TOTAL_IMAGE_BYTES) {
            return null
        }
        val mime = when {
            path.lowercase().endsWith(".png") -> "image/png"
            path.lowercase().endsWith(".webp") -> "image/webp"
            path.lowercase().endsWith(".gif") -> "image/gif"
            else -> "image/jpeg"
        }
        val b64 = Base64.getEncoder().encodeToString(bytes)
        val alt = escapeHtml(imgEl.attr("alt"))
        return "<img src=\"data:$mime;base64,$b64\" alt=\"$alt\" />" to bytes.size.toLong()
    }

    private fun isDrmEncrypted(encryptionXmlBytes: ByteArray): Boolean {
        return runCatching {
            val doc = Jsoup.parse(encryptionXmlBytes.toString(Charsets.UTF_8), "", Parser.xmlParser())
            val encryptedData = doc.select("EncryptedData, enc\\:EncryptedData")
            if (encryptedData.isEmpty()) return false
            encryptedData.any { ed ->
                val alg = ed.select("EncryptionMethod, enc\\:EncryptionMethod").attr("Algorithm").trim()
                alg.isNotEmpty() && alg !in FONT_OBFUSCATION_ALGORITHMS
            }
        }.getOrDefault(false)
    }

    private fun findOpfPath(entries: Map<String, ByteArray>): String? {
        val containerBytes = entries.entries.firstOrNull {
            it.key.equals("META-INF/container.xml", ignoreCase = true)
        }?.value
        if (containerBytes != null) {
            val doc = Jsoup.parse(containerBytes.toString(Charsets.UTF_8), "", Parser.xmlParser())
            val fullPath = doc.select("rootfile").firstOrNull()?.attr("full-path")?.trim()
            if (!fullPath.isNullOrEmpty()) {
                return normalizeZipPath(fullPath)
            }
        }
        return entries.keys.firstOrNull { it.lowercase().endsWith(".opf") }
    }

    private fun findEntryBytes(entries: Map<String, ByteArray>, path: String): ByteArray? {
        entries[path]?.let { return it }
        return entries.entries.firstOrNull { it.key.equals(path, ignoreCase = true) }?.value
    }

    private fun normalizeZipPath(raw: String): String {
        val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        val parts = decoded.replace('\\', '/').split('/')
        val resolved = ArrayDeque<String>()
        for (p in parts) {
            when (p) {
                "", "." -> Unit
                ".." -> if (resolved.isNotEmpty()) resolved.removeLast()
                else -> resolved.addLast(p)
            }
        }
        return resolved.joinToString("/")
    }

    private fun resolveRelativePath(baseDir: String, href: String): String {
        val cleanHref = href.substringBefore('#').substringBefore('?')
        val combined = if (baseDir.isEmpty() || cleanHref.startsWith("/")) cleanHref else "$baseDir/$cleanHref"
        return normalizeZipPath(combined)
    }

    private fun readCapped(zis: ZipInputStream, maxBytes: Int): ByteArray? {
        val buf = ByteArray(8192)
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        while (true) {
            val n = zis.read(buf)
            if (n == -1) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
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
              body {
                margin: 0;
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
              .epub-quote {
                margin: 0.85em 0;
                padding: 0.6em 0.9em;
                border-left: 3px solid var(--accent);
                color: var(--muted);
              }
              .epub-li { padding-left: 0.6em; }
              .epub-chapter-break {
                border: none;
                border-top: 1px solid var(--border);
                margin: 1.8em 0;
              }
              .img-block { text-align: center; margin: 1em 0; }
              img { max-width: 100%; height: auto; border-radius: 6px; }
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
}
