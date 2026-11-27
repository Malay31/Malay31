package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PdfDocumentDao {
    @Query("SELECT * FROM pdf_documents ORDER BY isPinned DESC, lastOpenedAt DESC")
    fun observeAllDocuments(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE openedCount > 0 ORDER BY lastOpenedAt DESC LIMIT :limit")
    fun observeRecentDocuments(limit: Int = 5): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE uriString = :uriString LIMIT 1")
    fun observeDocument(uriString: String): Flow<PdfDocumentEntity?>

    @Query("SELECT * FROM pdf_documents WHERE uriString = :uriString LIMIT 1")
    suspend fun getDocumentByUri(uriString: String): PdfDocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(document: PdfDocumentEntity)

    @Query("UPDATE pdf_documents SET lastOpenedAt = :timestamp, openedCount = openedCount + 1 WHERE uriString = :uriString")
    suspend fun markOpened(uriString: String, timestamp: Long)

    @Query("UPDATE pdf_documents SET lastOpenedPage = :pageIndex, lastOpenedAt = :timestamp WHERE uriString = :uriString")
    suspend fun updateReadingProgress(uriString: String, pageIndex: Int, timestamp: Long)

    @Query("UPDATE pdf_documents SET isPinned = :isPinned WHERE uriString = :uriString")
    suspend fun updatePinned(uriString: String, isPinned: Boolean)

    @Query("UPDATE pdf_documents SET isFavorite = :isFavorite WHERE uriString = :uriString")
    suspend fun updateFavorite(uriString: String, isFavorite: Boolean)

    @Query("UPDATE pdf_documents SET displayName = :displayName WHERE uriString = :uriString")
    suspend fun updateDisplayName(uriString: String, displayName: String)

    @Query("UPDATE pdf_documents SET pageCount = :pageCount, fileSizeBytes = :fileSizeBytes WHERE uriString = :uriString")
    suspend fun updateDocumentMetrics(uriString: String, pageCount: Int, fileSizeBytes: Long)

    @Query("UPDATE pdf_documents SET cachedSummaryJson = :summaryJson, cachedSummaryAt = :timestamp WHERE uriString = :uriString")
    suspend fun updateCachedSummary(uriString: String, summaryJson: String?, timestamp: Long?)

    @Query("DELETE FROM pdf_documents WHERE uriString = :uriString")
    suspend fun deleteDocument(uriString: String)
}

@Dao
interface PdfBookmarkDao {
    @Query("SELECT * FROM pdf_bookmarks WHERE documentUri = :documentUri ORDER BY pageIndex ASC")
    fun observeBookmarksForDocument(documentUri: String): Flow<List<PdfBookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(bookmark: PdfBookmarkEntity)

    @Query("DELETE FROM pdf_bookmarks WHERE documentUri = :documentUri AND pageIndex = :pageIndex")
    suspend fun deleteBookmark(documentUri: String, pageIndex: Int)

    @Query("DELETE FROM pdf_bookmarks WHERE documentUri = :documentUri")
    suspend fun deleteAllForDocument(documentUri: String)
}
