package com.myreader.app.parser

import com.myreader.app.model.DocumentFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocxParserTest {

    @Test
    fun parsesDocxParagraphsHeadingsFootnotesAndReferences() {
        val documentXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                  <w:r><w:t>Ⅰ. 서론</w:t></w:r>
                </w:p>
                <w:p>
                  <w:r><w:t>학술 논문 읽기에서 각주는 매우 중요하다.</w:t></w:r>
                  <w:r><w:footnoteReference w:id="2"/></w:r>
                  <w:r><w:t> 두 번째 문장에도 보충 설명이 있다.</w:t></w:r>
                  <w:r><w:footnoteReference w:id="3"/></w:r>
                </w:p>
                <w:p>
                  <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                  <w:r><w:t>참고문헌</w:t></w:r>
                </w:p>
                <w:p>
                  <w:r><w:t>홍길동 (2024). 한국어 논문 읽기 연구.</w:t></w:r>
                </w:p>
              </w:body>
            </w:document>
        """.trimIndent()

        val footnotesXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:footnotes xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:footnote w:type="separator" w:id="-1"><w:p><w:r><w:t>---</w:t></w:r></w:p></w:footnote>
              <w:footnote w:type="continuationSeparator" w:id="0"><w:p><w:r><w:t>---</w:t></w:r></w:p></w:footnote>
              <w:footnote w:id="2">
                <w:p><w:r><w:t>첫 번째 각주의 핵심 설명입니다.</w:t></w:r></w:p>
              </w:footnote>
              <w:footnote w:id="3">
                <w:p><w:r><w:t>두 번째 각주의 보충 인용입니다.</w:t></w:r></w:p>
              </w:footnote>
            </w:footnotes>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(documentXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("word/footnotes.xml"))
            zos.write(footnotesXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val parsed = DocxParser.parse(
            inputStream = ByteArrayInputStream(baos.toByteArray()),
            documentId = "doc_1",
            title = "테스트 논문"
        )

        assertEquals(DocumentFormat.DOCX, parsed.format)
        assertEquals(4, parsed.paragraphs.size)
        assertEquals(2, parsed.toc.size)
        assertEquals("Ⅰ. 서론", parsed.toc[0].title)
        assertEquals("참고문헌", parsed.toc[1].title)

        // 내부 id 2, 3 -> 화면 표시용 1, 2로 깔끔하게 순번 매핑
        assertEquals(2, parsed.footnotes.size)
        assertEquals("첫 번째 각주의 핵심 설명입니다.", parsed.footnotes["1"]?.text)
        assertEquals("두 번째 각주의 보충 인용입니다.", parsed.footnotes["2"]?.text)

        val bodyPara = parsed.paragraphs[1]
        assertEquals(listOf("1", "2"), bodyPara.footnoteRefs.map { it.number })
        assertFalse(bodyPara.isReferenceSection)
        assertTrue(parsed.paragraphs[2].isReferenceSection)
        assertTrue(parsed.paragraphs[3].isReferenceSection)
    }
}
