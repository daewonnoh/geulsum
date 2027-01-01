package com.myreader.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val format: String,
    val localFilePath: String?,
    val pageCount: Int,
    val lastSegmentIndex: Int = 0,
    val totalSegments: Int = 0,
    val addedAtEpochMs: Long = System.currentTimeMillis(),
    val lastOpenedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "pronunciation_rules")
data class PronunciationRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val pattern: String,
    val replacement: String,
    val isRegex: Boolean = false,
    val enabled: Boolean = true
)

@Entity(tableName = "annotations")
data class AnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentId: String,
    val paragraphIndex: Int,
    val sentenceIndex: Int,
    val quoteText: String,
    val colorName: String = "YELLOW",
    val noteText: String? = null,
    val voiceMemoPath: String? = null,
    val voiceDurationMs: Long = 0L,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "document_crops")
data class DocumentCropEntity(
    @PrimaryKey val documentId: String,
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
)

@Entity(
    tableName = "reading_logs",
    primaryKeys = ["dateKey", "documentId"]
)
data class ReadingLogEntity(
    val dateKey: String,
    val documentId: String,
    val documentTitle: String,
    val documentFormat: String,
    val durationSeconds: Long = 0L,
    val sentenceCount: Int = 0,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)
