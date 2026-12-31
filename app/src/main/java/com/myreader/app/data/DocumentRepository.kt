package com.myreader.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.myreader.app.model.CropMargins
import com.myreader.app.model.DocumentFormat
import com.myreader.app.model.FootnoteItem
import com.myreader.app.model.ParagraphBlock
import com.myreader.app.model.ParsedDocument
import com.myreader.app.model.TocEntry
import com.myreader.app.parser.DocxParser
import com.myreader.app.parser.EpubParser
import com.myreader.app.parser.HwpxParser
import com.myreader.app.parser.MarkdownTxtParser
import com.myreader.app.parser.PdfOcrParser
import com.myreader.app.parser.PdfParser
import com.myreader.app.parser.SamplePaperProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
private data class CachedOcrPayload(
    val paragraphs: List<ParagraphBlock>,
    val footnotes: Map<String, FootnoteItem>,
    val toc: List<TocEntry>,
    val pageCount: Int
)

class DocumentRepository(
    private val context: Context,
    private val documentDao: DocumentDao,
    private val cropDao: DocumentCropDao
) {
    private val cacheJson = Json { ignoreUnknownKeys = true }
    private val ocrCacheDir: File by lazy { File(context.filesDir, "ocr_cache").apply { mkdirs() } }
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
            val lowerName = displayName.lowercase()
            val format = when {
                lowerName.endsWith(".md") || lowerName.endsWith(".markdown") || mimeType.contains("markdown") -> DocumentFormat.MARKDOWN
                lowerName.endsWith(".txt") || mimeType == "text/plain" -> DocumentFormat.TXT
                lowerName.endsWith(".epub") || mimeType.contains("epub") -> DocumentFormat.EPUB
                lowerName.endsWith(".hwpx") || mimeType.contains("hwpx") || mimeType.contains("hwp+zip") -> DocumentFormat.HWPX
                lowerName.endsWith(".hwp") -> throw IllegalArgumentException(
                    "구형 HWP 파일은 한글(HWP)에서 '다른 이름으로 저장 → HWPX(한글 표준 문서)'로 저장한 뒤 불러오시면 100% 정확하게 읽을 수 있습니다."
                )
                lowerName.endsWith(".docx") || mimeType.contains("wordprocessingml") -> DocumentFormat.DOCX
                lowerName.endsWith(".pdf") || mimeType.contains("pdf") -> DocumentFormat.PDF
                else -> throw IllegalArgumentException("PDF, DOCX, HWPX, EPUB, MD 또는 TXT 파일만 지원합니다: $displayName")
            }

            val docId = UUID.randomUUID().toString()
            val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
            val ext = when (format) {
                DocumentFormat.PDF -> "pdf"
                DocumentFormat.DOCX -> "docx"
                DocumentFormat.HWPX -> "hwpx"
                DocumentFormat.EPUB -> "epub"
                DocumentFormat.MARKDOWN -> "md"
                DocumentFormat.TXT -> "txt"
                DocumentFormat.SAMPLE -> "txt"
            }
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

    suspend fun loadParsedDocument(
        entity: DocumentEntity,
        forceOcr: Boolean = false,
        onOcrProgress: (currentPage: Int, totalPages: Int) -> Unit = { _, _ -> }
    ): Result<ParsedDocument> = withContext(Dispatchers.IO) {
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

            if (format == DocumentFormat.PDF) {
                val cacheFile = File(ocrCacheDir, "${entity.id}_v5.json")
                if (!forceOcr && cacheFile.exists()) {
                    val cached = runCatching {
                        val payload = cacheJson.decodeFromString<CachedOcrPayload>(cacheFile.readText())
                        ParsedDocument(
                            id = entity.id,
                            title = entity.title,
                            format = DocumentFormat.PDF,
                            localFilePath = file.absolutePath,
                            paragraphs = payload.paragraphs,
                            footnotes = payload.footnotes,
                            toc = payload.toc,
                            pageCount = payload.pageCount
                        )
                    }.getOrNull()
                    if (cached != null) return@runCatching cached
                }

                if (forceOcr) {
                    val qualityResult = runCatching {
                        PdfParser.parseWithQuality(file, entity.id, entity.title, crop)
                    }.getOrNull()
                    // 사용자가 명시적으로 강제 OCR을 요청한 경우 정상 판정된 줄도 건너뛰지 않고 전체 페이지 OCR 수행
                    val ocrDoc = PdfOcrParser.parseHybrid(
                        file = file,
                        documentId = entity.id,
                        title = entity.title,
                        pdfBoxPagesLines = null,
                        pagesImageRects = qualityResult?.pagesImageRects,
                        cropMargins = crop,
                        onProgress = onOcrProgress
                    )
                    saveOcrCache(cacheFile, ocrDoc)
                    return@runCatching ocrDoc
                }

                val qualityResult = PdfParser.parseWithQuality(file, entity.id, entity.title, crop)
                if (qualityResult.needsOcrFallback) {
                    val ocrDoc = runCatching {
                        PdfOcrParser.parseHybrid(
                            file = file,
                            documentId = entity.id,
                            title = entity.title,
                            pdfBoxPagesLines = qualityResult.pagesLines,
                            pagesImageRects = qualityResult.pagesImageRects,
                            cropMargins = crop,
                            onProgress = onOcrProgress
                        )
                    }.getOrNull()
                    if (ocrDoc != null && ocrDoc.paragraphs.isNotEmpty()) {
                        saveOcrCache(cacheFile, ocrDoc)
                        return@runCatching ocrDoc
                    }
                }
                return@runCatching qualityResult.document
            }

            parseLocalFile(entity.id, entity.title, format, file, crop)
        }
    }

    private fun saveOcrCache(cacheFile: File, doc: ParsedDocument) {
        runCatching {
            val payload = CachedOcrPayload(
                paragraphs = doc.paragraphs,
                footnotes = doc.footnotes,
                toc = doc.toc,
                pageCount = doc.pageCount
            )
            cacheFile.writeText(cacheJson.encodeToString(payload))
        }
    }

    suspend fun clearOcrCache(docId: String) = withContext(Dispatchers.IO) {
        runCatching { File(ocrCacheDir, "$docId.json").delete() }
        runCatching { File(ocrCacheDir, "${docId}_v2.json").delete() }
        runCatching { File(ocrCacheDir, "${docId}_v3.json").delete() }
        runCatching { File(ocrCacheDir, "${docId}_v4.json").delete() }
        runCatching { File(ocrCacheDir, "${docId}_v5.json").delete() }
    }

    suspend fun saveProgress(docId: String, segmentIndex: Int, totalSegments: Int) = withContext(Dispatchers.IO) {
        documentDao.updateProgress(docId, segmentIndex, totalSegments)
    }

    suspend fun deleteDocument(entity: DocumentEntity) = withContext(Dispatchers.IO) {
        entity.localFilePath?.let { path ->
            runCatching { File(path).delete() }
        }
        runCatching { File(ocrCacheDir, "${entity.id}.json").delete() }
        runCatching { File(ocrCacheDir, "${entity.id}_v2.json").delete() }
        runCatching { File(ocrCacheDir, "${entity.id}_v3.json").delete() }
        runCatching { File(ocrCacheDir, "${entity.id}_v4.json").delete() }
        runCatching { File(ocrCacheDir, "${entity.id}_v5.json").delete() }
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
            DocumentFormat.HWPX -> file.inputStream().use {
                HwpxParser.parse(it, docId, title, file.absolutePath)
            }
            DocumentFormat.EPUB -> file.inputStream().use {
                EpubParser.parse(it, docId, title, file.absolutePath)
            }
            DocumentFormat.MARKDOWN, DocumentFormat.TXT -> file.inputStream().use {
                MarkdownTxtParser.parse(it, docId, title, format, file.absolutePath)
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
