package com.myreader.app.parser

import com.myreader.app.model.DocumentFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class HwpxParserTest {

    @Test
    fun parsesHwpxParagraphsFootnotesAndTable() {
        val sectionXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <hs:sec xmlns:hs="http://www.hancom.co.kr/hwpml/2011/section"
                    xmlns:hp="http://www.hancom.co.kr/hwpml/2011/paragraph">
              <hp:p>
                <hp:run><hp:t>1. 서론</hp:t></hp:run>
              </hp:p>
              <hp:p>
                <hp:run>
                  <hp:t>한글 표준 문서는 각주를 정확히 보존한다.</hp:t>
                  <hp:ctrl>
                    <hp:footNote>
                      <hp:subList>
                        <hp:p><hp:run><hp:t>첫 번째 HWPX 각주 설명입니다.</hp:t></hp:run></hp:p>
                      </hp:subList>
                    </hp:footNote>
                  </hp:ctrl>
                </hp:run>
              </hp:p>
              <hp:p>
                <hp:run>
                  <hp:tbl>
                    <hp:tr>
                      <hp:tc>
                        <hp:subList>
                          <hp:p><hp:run><hp:t>표 셀 데이터 12.5%</hp:t></hp:run></hp:p>
                        </hp:subList>
                      </hp:tc>
                    </hp:tr>
                  </hp:tbl>
                </hp:run>
              </hp:p>
            </hs:sec>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("Contents/section0.xml"))
            zos.write(sectionXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val doc = HwpxParser.parse(
            inputStream = ByteArrayInputStream(baos.toByteArray()),
            documentId = "hwpx_1",
            title = "HWPX 테스트"
        )

        assertEquals(DocumentFormat.HWPX, doc.format)
        assertEquals(3, doc.paragraphs.size)
        assertTrue(doc.paragraphs[0].isHeading)
        assertEquals(1, doc.footnotes.size)
        assertEquals("첫 번째 HWPX 각주 설명입니다.", doc.footnotes["1"]?.text)
        assertTrue(doc.paragraphs[1].footnoteRefs.any { it.number == "1" })
        assertTrue(doc.paragraphs[2].isTableContent)
        assertNotNull(doc.richHtml)
        assertTrue(doc.richHtml!!.contains("data-p=\"1\""))
        assertTrue(doc.richHtml!!.contains("<table>"))
    }
}
