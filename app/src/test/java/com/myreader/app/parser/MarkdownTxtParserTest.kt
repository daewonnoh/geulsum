package com.myreader.app.parser

import com.myreader.app.model.DocumentFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class MarkdownTxtParserTest {

    @Test
    fun parsesMarkdownWithFrontmatterHeadingsFootnotesAndInlineCleanup() {
        val md = """
            ---
            title: AI 문학 연구 노트
            tags: [ai, literature]
            ---

            # 1. 서론

            이 문서는 **굵은 글씨**와 [공식 링크](https://example.com)를 포함합니다.[^1]

            > 인용문도 깔끔하게 읽힙니다.

            - 첫 번째 항목
            - 두 번째 항목

            [^1]: 각주 설명입니다.
        """.trimIndent()

        val parsed = MarkdownTxtParser.parse(
            inputStream = ByteArrayInputStream(md.toByteArray(Charsets.UTF_8)),
            documentId = "md-1",
            title = "fallback",
            format = DocumentFormat.MARKDOWN
        )

        assertEquals(DocumentFormat.MARKDOWN, parsed.format)
        assertEquals("AI 문학 연구 노트", parsed.title)
        assertEquals(1, parsed.toc.size)
        assertEquals("1. 서론", parsed.toc[0].title)
        assertEquals(1, parsed.footnotes.size)
        assertEquals("각주 설명입니다.", parsed.footnotes["1"]?.text)

        val bodyPara = parsed.paragraphs.first { it.text.contains("굵은 글씨") }
        assertFalse(bodyPara.text.contains("**"))
        assertFalse(bodyPara.text.contains("https://example.com"))
        assertTrue(bodyPara.text.contains("공식 링크"))
        assertEquals(1, bodyPara.footnoteRefs.size)
        assertNotNull(parsed.richHtml)
        assertTrue(parsed.richHtml!!.contains("data-p=\"0\" data-s=\"0\""))
        assertTrue(parsed.richHtml!!.contains("class=\"fn-ref\" data-fn=\"1\""))
    }

    @Test
    fun parsesPlainTextIntoParagraphs() {
        val txt = """
            1. 시작

            첫 번째 문단입니다. 두 번째 문장도 있습니다.

            두 번째 문단입니다.
        """.trimIndent()

        val parsed = MarkdownTxtParser.parse(
            inputStream = ByteArrayInputStream(txt.toByteArray(Charsets.UTF_8)),
            documentId = "txt-1",
            title = "메모",
            format = DocumentFormat.TXT
        )

        assertEquals(DocumentFormat.TXT, parsed.format)
        assertEquals(3, parsed.paragraphs.size)
        assertTrue(parsed.paragraphs[0].isHeading)
        assertEquals(1, parsed.toc.size)
        assertNotNull(parsed.richHtml)
    }
}
