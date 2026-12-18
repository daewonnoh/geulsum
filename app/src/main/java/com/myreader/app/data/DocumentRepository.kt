package com.myreader.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.myreader.app.model.CropMargins
import com.myreader.app.model.DocumentFormat
import com.myreader.app.model.ParsedDocument
import com.myreader.app.parser.DocxParser
import com.myreader.app.parser.PdfParser
import com.myreader.app.parser.SamplePaperProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class DocumentRepository(
    private val context: Context,
    private val documentDao: DocumentDao,
    private val cropDao: DocumentCropDao
) {
    val documents: Flow<List<DocumentEntity>> = documentDao.observeAll()

    suspend fun ensureSampleDocument() = withContext(Dispatchers.IO) {
        val existing = documentDao.getById(SamplePaperProvider.SAMPLE_DOC_ID)
        if (existing == null) {
            val sample = SamplePaperProvider.createSamplePaper()
            documentDao.upsert(
                DocumentEntity(
                    id = sample.id,
                    title = sample.title,
                    format = DocumentFormat.SAMPLE.name,
                    localFilePath = null,
                    pageCount = sample.pageCount
                )
            )
        }
    }

    suspend fun importDocument(uri: Uri): Result<DocumentEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = queryDisplayName(uri) ?: "document_${System.currentTimeMillis()}"
            val mimeType = context.contentResolver.getType(uri)?.lowercase().orEmpty()
            val format = when {
                displayName.lowercase().endsWith(".docx") || mimeType.contains("wordprocessingml") -> DocumentFormat.DOCX
                displayName.lowercase().endsWith(".pdf") || mimeType.contains("pdf") -> DocumentFormat.PDF
                else -> throw IllegalArgumentException("PDF 또는 DOCX 파일만 지원합니다: $displayName")
            }

            val docId = UUID.randomUUID().toString()
            val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
            val ext = if (format == DocumentFormat.PDF) "pdf" else "docx"
            val destFile = File(docsDir, "$docId.$ext")

            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalStateException("파일을 열 수 없습니다.")

            val title = displayName.substringBeforeLast('.')
            val parsed = parseLocalFile(docId, title, format, destFile, CropMargins())

            val entity = DocumentEntity(
                id = docId,
                title = title,
                format = format.name,
                localFilePath = destFile.absolutePath,
                pageCount = parsed.pageCount
            )
            documentDao.upsert(entity)
            entity
        }
    }

    suspend fun loadParsedDocument(entity: DocumentEntity): Result<ParsedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val format = runCatching { DocumentFormat.valueOf(entity.format) }
                .getOrDefault(DocumentFormat.SAMPLE)

            if (format == DocumentFormat.SAMPLE) {
                return@runCatching SamplePaperProvider.createSamplePaper()
            }

            val path = entity.localFilePath ?: throw IllegalStateException("저장된 파일 경로가 없습니다.")
            val file = File(path)
            if (!file.exists()) throw IllegalStateException("문서 파일을 찾을 수 없습니다.")

            val crop = cropDao.getForDocument(entity.id)?.let {
                CropMargins(it.left, it.top, it.right, it.bottom)
            } ?: CropMargins()
            parseLocalFile(entity.id, entity.title, format, file, crop)
        }
    }

    suspend fun saveProgress(docId: String, segmentIndex: Int, totalSegments: Int) = withContext(Dispatchers.IO) {
        documentDao.updateProgress(docId, segmentIndex, totalSegments)
    }

    suspend fun deleteDocument(entity: DocumentEntity) = withContext(Dispatchers.IO) {
        entity.localFilePath?.let { path ->
            runCatching { File(path).delete() }
        }
        documentDao.deleteById(entity.id)
    }

    suspend fun saveCropMargins(docId: String, margins: CropMargins) = withContext(Dispatchers.IO) {
        cropDao.upsert(
            DocumentCropEntity(
                documentId = docId,
                left = margins.left,
                top = margins.top,
                right = margins.right,
                bottom = margins.bottom
            )
        )
    }

    private fun parseLocalFile(
        docId: String,
        title: String,
        format: DocumentFormat,
        file: File,
        cropMargins: CropMargins
    ): ParsedDocument {
        return when (format) {
            DocumentFormat.DOCX -> file.inputStream().use {
                DocxParser.parse(it, docId, title, file.absolutePath)
            }
            DocumentFormat.PDF -> PdfParser.parse(file, docId, title, cropMargins)
            DocumentFormat.SAMPLE -> SamplePaperProvider.createSamplePaper()
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment
    }
}
