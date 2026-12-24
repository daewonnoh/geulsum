package com.myreader.app.data

import com.myreader.app.model.AnnotationItem
import com.myreader.app.model.ParsedDocument
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class NoteExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    MARKDOWN(label = "MD", extension = "md", mimeType = "text/markdown"),
    TXT(label = "TXT", extension = "txt", mimeType = "text/plain")
}

object MarkdownExporter {

    fun buildSafeFileName(documentTitle: String, format: NoteExportFormat): String {
        val cleaned = documentTitle
            .replace(Regex("[/\\\\:*?\"<>|\\r\\n]+"), "_")
            .trim()
            .trim('.')
            .take(50)
            .ifBlank { "geulsum_notes" }
        return "${cleaned}_글숨노트.${format.extension}"
    }

    fun export(
        document: ParsedDocument,
        annotations: List<AnnotationItem>,
        format: NoteExportFormat = NoteExportFormat.MARKDOWN
    ): String {
        return when (format) {
            NoteExportFormat.MARKDOWN -> exportMarkdown(document, annotations)
            NoteExportFormat.TXT -> exportPlainText(document, annotations)
        }
    }

    fun exportMarkdown(document: ParsedDocument, annotations: List<AnnotationItem>): String {
        val sb = StringBuilder()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA)

        sb.appendLine("# ${document.title}")
        sb.appendLine()
        sb.appendLine("- 형식: ${document.format.name}")
        sb.appendLine("- 내보낸 시각: ${dateFormat.format(Date())}")
        sb.appendLine("- 총 기록 수: ${annotations.size}건")
        sb.appendLine()
        sb.appendLine("---")
        sb.appendLine()

        if (annotations.isEmpty()) {
            sb.appendLine("저장된 하이라이트나 메모가 없습니다.")
            return sb.toString()
        }

        annotations.forEachIndexed { idx, item ->
            sb.appendLine("## ${idx + 1}. [${item.color.labelKo} 하이라이트] (문단 ${item.paragraphIndex + 1})")
            sb.appendLine()
            sb.appendLine("> ${item.quoteText}")
            sb.appendLine()
            if (!item.noteText.isNullOrBlank()) {
                sb.appendLine("- **텍스트 메모**: ${item.noteText}")
            }
            if (!item.voiceMemoPath.isNullOrBlank()) {
                val sec = (item.voiceDurationMs / 1000.0)
                sb.appendLine("- **음성 메모**: 녹음 파일 첨부 (${String.format(Locale.US, "%.1f", sec)}초)")
            }
            sb.appendLine("- 기록 시각: ${dateFormat.format(Date(item.createdAtEpochMs))}")
            sb.appendLine()
        }

        return sb.toString()
    }

    fun exportPlainText(document: ParsedDocument, annotations: List<AnnotationItem>): String {
        val sb = StringBuilder()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA)

        sb.appendLine(document.title)
        sb.appendLine("형식: ${document.format.name} | 내보낸 시각: ${dateFormat.format(Date())} | 총 기록 수: ${annotations.size}건")
        sb.appendLine("========================================")
        sb.appendLine()

        if (annotations.isEmpty()) {
            sb.appendLine("저장된 하이라이트나 메모가 없습니다.")
            return sb.toString()
        }

        annotations.forEachIndexed { idx, item ->
            sb.appendLine("[${idx + 1}] ${item.color.labelKo} 하이라이트 (문단 ${item.paragraphIndex + 1})")
            sb.appendLine(item.quoteText)
            if (!item.noteText.isNullOrBlank()) {
                sb.appendLine("메모: ${item.noteText}")
            }
            if (!item.voiceMemoPath.isNullOrBlank()) {
                val sec = (item.voiceDurationMs / 1000.0)
                sb.appendLine("음성 메모: 녹음 파일 첨부 (${String.format(Locale.US, "%.1f", sec)}초)")
            }
            sb.appendLine("기록 시각: ${dateFormat.format(Date(item.createdAtEpochMs))}")
            sb.appendLine("----------------------------------------")
            sb.appendLine()
        }

        return sb.toString()
    }
}
