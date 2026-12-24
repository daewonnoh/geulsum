package com.myreader.app.data

import com.myreader.app.model.AnnotationItem
import com.myreader.app.model.DocumentFormat
import com.myreader.app.model.HighlightColor
import com.myreader.app.model.ParsedDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownExporterTest {

    private val sampleDoc = ParsedDocument(
        id = "d1",
        title = "AI 문학/연구: 테스트?",
        format = DocumentFormat.PDF,
        paragraphs = emptyList(),
        footnotes = emptyMap(),
        toc = emptyList()
    )

    private val sampleAnnotations = listOf(
        AnnotationItem(
            id = 1L,
            documentId = "d1",
            paragraphIndex = 0,
            sentenceIndex = 1,
            quoteText = "중요한 학술 문장입니다.",
            color = HighlightColor.YELLOW,
            noteText = "서론에서 재인용",
            createdAtEpochMs = 1700000000000L
        )
    )

    @Test
    fun buildsSafeFileNamesForMdAndTxt() {
        assertEquals("AI 문학_연구_ 테스트__글숨노트.md", MarkdownExporter.buildSafeFileName(sampleDoc.title, NoteExportFormat.MARKDOWN))
        assertEquals("AI 문학_연구_ 테스트__글숨노트.txt", MarkdownExporter.buildSafeFileName(sampleDoc.title, NoteExportFormat.TXT))
    }

    @Test
    fun exportsMarkdownByDefaultWithHeadingsAndBlockquotes() {
        val md = MarkdownExporter.export(sampleDoc, sampleAnnotations)
        assertTrue(md.startsWith("# AI 문학/연구: 테스트?"))
        assertTrue(md.contains("> 중요한 학술 문장입니다."))
        assertTrue(md.contains("**텍스트 메모**: 서론에서 재인용"))
    }

    @Test
    fun exportsPlainTextWithoutMarkdownSyntax() {
        val txt = MarkdownExporter.export(sampleDoc, sampleAnnotations, NoteExportFormat.TXT)
        assertFalse(txt.startsWith("# "))
        assertFalse(txt.contains("> 중요한"))
        assertFalse(txt.contains("**텍스트 메모**"))
        assertTrue(txt.contains("[1] 노랑 하이라이트 (문단 1)"))
        assertTrue(txt.contains("메모: 서론에서 재인용"))
    }
}
