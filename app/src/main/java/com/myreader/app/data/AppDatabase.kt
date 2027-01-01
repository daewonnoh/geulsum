package com.myreader.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents ORDER BY lastOpenedAtEpochMs DESC")
    fun observeAll(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DocumentEntity)

    @Query("UPDATE documents SET lastSegmentIndex = :segmentIndex, totalSegments = :totalSegments, lastOpenedAtEpochMs = :openedAt WHERE id = :id")
    suspend fun updateProgress(id: String, segmentIndex: Int, totalSegments: Int, openedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface PronunciationRuleDao {
    @Query("SELECT * FROM pronunciation_rules ORDER BY id DESC")
    fun observeAll(): Flow<List<PronunciationRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: PronunciationRuleEntity): Long

    @Delete
    suspend fun delete(rule: PronunciationRuleEntity)

    @Query("UPDATE pronunciation_rules SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)
}

@Dao
interface AnnotationDao {
    @Query("SELECT * FROM annotations WHERE documentId = :documentId ORDER BY paragraphIndex ASC, sentenceIndex ASC, createdAtEpochMs ASC")
    fun observeForDocument(documentId: String): Flow<List<AnnotationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AnnotationEntity): Long

    @Delete
    suspend fun delete(entity: AnnotationEntity)

    @Query("DELETE FROM annotations WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface DocumentCropDao {
    @Query("SELECT * FROM document_crops WHERE documentId = :documentId LIMIT 1")
    fun observeForDocument(documentId: String): Flow<DocumentCropEntity?>

    @Query("SELECT * FROM document_crops WHERE documentId = :documentId LIMIT 1")
    suspend fun getForDocument(documentId: String): DocumentCropEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DocumentCropEntity)
}

@Dao
interface ReadingLogDao {
    @Query("SELECT * FROM reading_logs ORDER BY dateKey DESC, updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<ReadingLogEntity>>

    @Query("SELECT * FROM reading_logs WHERE dateKey = :dateKey AND documentId = :documentId LIMIT 1")
    suspend fun getLog(dateKey: String, documentId: String): ReadingLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ReadingLogEntity)
}

@Database(
    entities = [
        DocumentEntity::class,
        PronunciationRuleEntity::class,
        AnnotationEntity::class,
        DocumentCropEntity::class,
        ReadingLogEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun pronunciationRuleDao(): PronunciationRuleDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun documentCropDao(): DocumentCropDao
    abstract fun readingLogDao(): ReadingLogDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_logs` (
                        `dateKey` TEXT NOT NULL,
                        `documentId` TEXT NOT NULL,
                        `documentTitle` TEXT NOT NULL,
                        `documentFormat` TEXT NOT NULL,
                        `durationSeconds` INTEGER NOT NULL,
                        `sentenceCount` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`dateKey`, `documentId`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "myreader.db"
                ).addMigrations(MIGRATION_2_3)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
