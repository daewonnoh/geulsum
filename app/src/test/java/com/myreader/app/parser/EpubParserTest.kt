package com.myreader.app.parser

import com.myreader.app.model.DocumentFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubParserTest {

    private fun buildZip(files: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((path, content) in files) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun parsesEpub3ChaptersTocFootnotesAndRichHtml() {
        val epubBytes = buildZip(
            mapOf(
                "mimetype" to "application/epub+zip",
                "META-INF/container.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                """.trimIndent(),
                "OEBPS/content.opf" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>테스트 학술 단행본</dc:title>
                      </metadata>
                      <manifest>
                        <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                        <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="ch2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine>
                        <itemref idref="nav" linear="no"/>
                        <itemref idref="ch1"/>
                        <itemref idref="ch2"/>
                      </spine>
                    </package>
                """.trimIndent(),
                "OEBPS/nav.xhtml" to "<html><body><nav><h1>목차</h1></nav></body></html>",
                "OEBPS/ch1.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                      <body>
                        <h1>제1장 서론</h1>
                        <p>이것은 첫 번째 본문 문장입니다.<a epub:type="noteref" href="#fn1">1</a> 두 번째 문장도 이어집니다.</p>
                        <aside id="fn1" epub:type="footnote"><p>1 첫 번째 각주 설명입니다.</p></aside>
                      </body>
                    </html>
                """.trimIndent(),
                "OEBPS/ch2.xhtml" to """
                    <html>
                      <body>
                        <h2>제2장 결론</h2>
                        <p>Academic reading works seamlessly in English too.</p>
                      </body>
                    </html>
                """.trimIndent()
            )
        )

        val parsed = EpubParser.parse(ByteArrayInputStream(epubBytes), "doc-1", "테스트 학술 단행본")
        assertEquals(DocumentFormat.EPUB, parsed.format)
        assertEquals(2, parsed.pageCount)
        assertEquals(2, parsed.toc.size)
        assertEquals("제1장 서론", parsed.toc[0].title)
        assertEquals("제2장 결론", parsed.toc[1].title)

        // 각주가 본문 큐에서 분리되고 참조로 연결되었는지 확인
        assertEquals(1, parsed.footnotes.size)
        assertTrue(parsed.footnotes["1"]!!.text.contains("첫 번째 각주 설명입니다"))
        val bodyPara = parsed.paragraphs.first { it.text.contains("첫 번째 본문 문장") }
        assertEquals(1, bodyPara.footnoteRefs.size)
        assertFalse(parsed.paragraphs.any { it.text.contains("첫 번째 각주 설명입니다") })

        // DocxOriginalView 호환 리치 HTML 검증
        assertNotNull(parsed.richHtml)
        assertTrue(parsed.richHtml!!.contains("data-p=\"0\" data-s=\"0\""))
        assertTrue(parsed.richHtml!!.contains("class=\"fn-ref\" data-fn=\"1\""))
    }

    @Test
    fun parsesMalformedEpub2HtmlWithoutError() {
        val epubBytes = buildZip(
            mapOf(
                "META-INF/container.xml" to """
                    <container version="1.0">
                      <rootfiles><rootfile full-path="content.opf"/></rootfiles>
                    </container>
                """.trimIndent(),
                "content.opf" to """
                    <package version="2.0">
                      <metadata><dc:title>구형 EPUB</dc:title></metadata>
                      <manifest><item id="c1" href="text/ch1.html" media-type="application/xhtml+xml"/></manifest>
                      <spine><itemref idref="c1"/></spine>
                    </package>
                """.trimIndent(),
                "text/ch1.html" to "<html><body><p>줄바꿈&nbsp;테스트<br>계속 읽는 문장입니다.</p></body></html>"
            )
        )

        val parsed = EpubParser.parse(ByteArrayInputStream(epubBytes), "doc-2", "구형 EPUB")
        assertEquals(1, parsed.paragraphs.size)
        assertTrue(parsed.paragraphs[0].text.contains("줄바꿈 테스트"))
        assertTrue(parsed.paragraphs[0].text.contains("계속 읽는 문장입니다."))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDrmEncryptedEpub() {
        val epubBytes = buildZip(
            mapOf(
                "META-INF/encryption.xml" to """
                    <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <EncryptedData xmlns="http://www.w3.org/2001/04/xmlenc#">
                        <EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/>
                      </EncryptedData>
                    </encryption>
                """.trimIndent(),
                "OEBPS/ch1.xhtml" to "<html><body><p>암호화됨</p></body></html>"
            )
        )
        EpubParser.parse(ByteArrayInputStream(epubBytes), "doc-drm", "DRM 책")
    }

    @Test
    fun allowsFontObfuscatedEpub() {
        val epubBytes = buildZip(
            mapOf(
                "META-INF/encryption.xml" to """
                    <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <EncryptedData xmlns="http://www.w3.org/2001/04/xmlenc#">
                        <EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/>
                      </EncryptedData>
                    </encryption>
                """.trimIndent(),
                "content.opf" to """
                    <package><manifest><item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/></manifest>
                    <spine><itemref idref="c1"/></spine></package>
                """.trimIndent(),
                "ch1.xhtml" to "<html><body><p>폰트 난독화만 있는 정상 전자책입니다.</p></body></html>"
            )
        )
        val parsed = EpubParser.parse(ByteArrayInputStream(epubBytes), "doc-font", "정상 책")
        assertEquals(1, parsed.paragraphs.size)
        assertTrue(parsed.paragraphs[0].text.contains("정상 전자책입니다."))
    }
}
