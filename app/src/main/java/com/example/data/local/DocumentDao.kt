package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object (DAO) for managing scanned document metadata,
 * file paths, timestamps, OCR summaries, and Recycle Bin retention in Room.
 */
@Dao
interface DocumentDao {

    // --- Active Document Query Operations (Exclude Trash) ---

    @Query("SELECT * FROM scanned_documents WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    fun getAllDocuments(): Flow<List<ScannedDocument>>

    @Query("SELECT id, title, filePath, thumbnailUri, fileType, fileSizeBytes, pageCount, category, summary, ocrSummary, isFavorite, createdAt, updatedAt, scannedTimestamp, isDeleted FROM scanned_documents WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    fun getAllDocumentMetadata(): Flow<List<DocumentMetadata>>

    @Query("SELECT * FROM scanned_documents WHERE id = :id LIMIT 1")
    suspend fun getDocumentById(id: Long): ScannedDocument?

    @Query("SELECT * FROM scanned_documents WHERE id = :id LIMIT 1")
    fun getDocumentByIdFlow(id: Long): Flow<ScannedDocument?>

    @Query("SELECT * FROM scanned_documents WHERE filePath = :filePath LIMIT 1")
    suspend fun getDocumentByFilePath(filePath: String): ScannedDocument?

    @Query("SELECT * FROM scanned_documents WHERE isFavorite = 1 AND isDeleted = 0 ORDER BY updatedAt DESC")
    fun getFavoriteDocuments(): Flow<List<ScannedDocument>>

    @Query("SELECT * FROM scanned_documents WHERE category = :category AND isDeleted = 0 ORDER BY updatedAt DESC")
    fun getDocumentsByCategory(category: String): Flow<List<ScannedDocument>>

    @Query("SELECT * FROM scanned_documents WHERE isDeleted = 0 AND (title LIKE '%' || :query || '%' OR extractedText LIKE '%' || :query || '%' OR summary LIKE '%' || :query || '%' OR ocrSummary LIKE '%' || :query || '%') ORDER BY updatedAt DESC")
    fun searchDocuments(query: String): Flow<List<ScannedDocument>>

    @Query("SELECT * FROM scanned_documents WHERE isDeleted = 0 AND (summary IS NOT NULL OR ocrSummary IS NOT NULL) ORDER BY updatedAt DESC")
    fun getDocumentsWithOcrSummary(): Flow<List<ScannedDocument>>

    @Query("SELECT * FROM scanned_documents WHERE isDeleted = 0 AND createdAt BETWEEN :startTimestamp AND :endTimestamp ORDER BY createdAt DESC")
    fun getDocumentsByDateRange(startTimestamp: Long, endTimestamp: Long): Flow<List<ScannedDocument>>

    @Query("SELECT * FROM scanned_documents WHERE isDeleted = 0 ORDER BY createdAt DESC LIMIT :limit")
    fun getRecentDocuments(limit: Int = 10): Flow<List<ScannedDocument>>

    @Query("SELECT SUM(fileSizeBytes) FROM scanned_documents WHERE isDeleted = 0")
    fun getTotalStorageUsageBytes(): Flow<Long?>

    @Query("SELECT COUNT(*) FROM scanned_documents WHERE isDeleted = 0")
    fun getDocumentCount(): Flow<Int>

    // --- F4 Feature: Trash / Recycle Bin Operations ---

    @Query("SELECT * FROM scanned_documents WHERE isDeleted = 1 ORDER BY deletedAt DESC")
    fun getTrashDocuments(): Flow<List<ScannedDocument>>

    @Query("SELECT COUNT(*) FROM scanned_documents WHERE isDeleted = 1")
    fun getTrashCount(): Flow<Int>

    @Query("UPDATE scanned_documents SET isDeleted = 1, deletedAt = :timestamp, isFavorite = 0, updatedAt = :timestamp WHERE id = :id")
    suspend fun moveToTrash(id: Long, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE scanned_documents SET isDeleted = 1, deletedAt = :timestamp, isFavorite = 0, updatedAt = :timestamp WHERE id IN (:ids)")
    suspend fun moveMultipleToTrash(ids: List<Long>, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE scanned_documents SET isDeleted = 0, deletedAt = NULL, updatedAt = :timestamp WHERE id = :id")
    suspend fun restoreFromTrash(id: Long, timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM scanned_documents WHERE isDeleted = 1 AND deletedAt < :cutoffTimestamp")
    suspend fun purgeOldTrash(cutoffTimestamp: Long)

    @Query("DELETE FROM scanned_documents WHERE isDeleted = 1")
    suspend fun emptyTrash()

    // --- Insert Operations ---

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: ScannedDocument): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocuments(documents: List<ScannedDocument>): List<Long>

    // --- Update Operations ---

    @Update
    suspend fun updateDocument(document: ScannedDocument)

    @Query("UPDATE scanned_documents SET extractedText = :extractedText, summary = :summary, ocrSummary = :ocrSummary, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateOcrResult(id: Long, extractedText: String?, summary: String?, ocrSummary: String?, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE scanned_documents SET filePath = :filePath, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateFilePath(id: Long, filePath: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE scanned_documents SET isFavorite = :isFavorite, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateFavoriteStatus(id: Long, isFavorite: Boolean, updatedAt: Long = System.currentTimeMillis())

    // --- Permanent Delete Operations ---

    @Delete
    suspend fun deleteDocument(document: ScannedDocument)

    @Query("DELETE FROM scanned_documents WHERE id = :id")
    suspend fun deleteDocumentById(id: Long)

    @Delete
    suspend fun deleteMultipleDocuments(documents: List<ScannedDocument>)

    @Query("DELETE FROM scanned_documents WHERE id IN (:ids)")
    suspend fun deleteDocumentsByIds(ids: List<Long>)

    @Query("DELETE FROM scanned_documents")
    suspend fun clearAll()
}
