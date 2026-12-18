package com.myreader.app.data

import com.myreader.app.model.AnnotationItem
import com.myreader.app.model.ParsedDocument
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MarkdownExporter {

    fun export(document: ParsedDocument, annotations: List<AnnotationItem>): String {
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
}
