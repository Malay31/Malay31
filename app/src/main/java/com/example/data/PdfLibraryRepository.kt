package com.example.data

import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

data class PdfSummary(
    val title: String,
    val documentType: String,
    val tldr: String,
    val keyTakeaways: List<String>,
    val actionItems: List<String>,
    val keyTopics: List<String>,
    val scopeLabel: String
) {
    fun toJsonString(): String {
        return JSONObject().apply {
            put("title", title)
            put("documentType", documentType)
            put("tldr", tldr)
            put("keyTakeaways", JSONArray(keyTakeaways))
            put("actionItems", JSONArray(actionItems))
            put("keyTopics", JSONArray(keyTopics))
            put("scopeLabel", scopeLabel)
        }.toString()
    }

    fun toPlainText(): String = toExportText(documentName = null)

    fun toExportText(documentName: String? = null): String = buildString {
        appendLine(title)
        appendLine("[$documentType • $scopeLabel]")
        if (!documentName.isNullOrBlank()) {
            appendLine("Document: $documentName")
        }
        appendLine()
        appendLine("Overview:")
        appendLine(tldr)
        if (keyTakeaways.isNotEmpty()) {
            appendLine()
            appendLine("Key Takeaways:")
            keyTakeaways.forEach { appendLine("• $it") }
        }
        if (actionItems.isNotEmpty()) {
            appendLine()
            appendLine("Action Items & Dates:")
            actionItems.forEach { appendLine("• $it") }
        }
        if (keyTopics.isNotEmpty()) {
            appendLine()
            appendLine("Topics: ${keyTopics.joinToString(", ")}")
        }
    }.trimEnd()

    fun buildExportFileName(documentName: String? = null): String {
        val rawBase = (documentName?.removeSuffix(".pdf")?.removeSuffix(".PDF")
            ?.takeIf { it.isNotBlank() } ?: title)
        val sanitized = rawBase
            .trim()
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_')
            .take(48)
            .ifBlank { "document" }
        return "${sanitized}_summary.txt"
    }

    companion object {
        fun fromJsonString(rawJson: String, fallbackScope: String = "Full Document"): PdfSummary {
            val json = JSONObject(rawJson)
            val takeawaysArray = json.optJSONArray("keyTakeaways") ?: JSONArray()
            val actionItemsArray = json.optJSONArray("actionItems") ?: JSONArray()
            val topicsArray = json.optJSONArray("keyTopics") ?: JSONArray()

            return PdfSummary(
                title = json.optString("title").ifBlank { "Document Summary" },
                documentType = json.optString("documentType").ifBlank { "PDF Document" },
                tldr = json.optString("tldr").ifBlank { "No overview generated." },
                keyTakeaways = (0 until takeawaysArray.length())
                    .mapNotNull { takeawaysArray.optString(it).takeIf(String::isNotBlank) },
                actionItems = (0 until actionItemsArray.length())
                    .mapNotNull { actionItemsArray.optString(it).takeIf(String::isNotBlank) },
                keyTopics = (0 until topicsArray.length())
                    .mapNotNull { topicsArray.optString(it).takeIf(String::isNotBlank) },
                scopeLabel = json.optString("scopeLabel").ifBlank { fallbackScope }
            )
        }
    }
}

class PdfLibraryRepository(
    private val documentDao: PdfDocumentDao,
    private val bookmarkDao: PdfBookmarkDao
) {
    val allDocuments: Flow<List<PdfDocumentEntity>> = documentDao.observeAllDocuments()

    fun observeRecentDocuments(limit: Int = RECENT_DOCUMENTS_LIMIT): Flow<List<PdfDocumentEntity>> =
        documentDao.observeRecentDocuments(limit)

    fun observeDocument(uriString: String): Flow<PdfDocumentEntity?> =
        documentDao.observeDocument(uriString)

    fun observeBookmarks(uriString: String): Flow<List<PdfBookmarkEntity>> =
        bookmarkDao.observeBookmarksForDocument(uriString)

    suspend fun recordImportedDocument(
        uriString: String,
        displayName: String,
        fileSizeBytes: Long,
        pageCount: Int
    ) {
        val existing = documentDao.getDocumentByUri(uriString)
        val now = System.currentTimeMillis()
        if (existing != null) {
            documentDao.upsertDocument(
                existing.copy(
                    displayName = displayName,
                    fileSizeBytes = fileSizeBytes,
                    pageCount = pageCount
                )
            )
        } else {
            documentDao.upsertDocument(
                PdfDocumentEntity(
                    uriString = uriString,
                    displayName = displayName,
                    fileSizeBytes = fileSizeBytes,
                    pageCount = pageCount,
                    lastOpenedPage = 0,
                    lastOpenedAt = now,
                    openedCount = 0
                )
            )
        }
    }

    suspend fun recordOpenedDocument(
        uriString: String,
        displayName: String,
        fileSizeBytes: Long,
        pageCount: Int,
        openedAt: Long = System.currentTimeMillis()
    ) {
        val existing = documentDao.getDocumentByUri(uriString)
        if (existing != null) {
            documentDao.upsertDocument(
                existing.copy(
                    displayName = displayName,
                    fileSizeBytes = fileSizeBytes,
                    pageCount = pageCount,
                    lastOpenedAt = openedAt,
                    openedCount = existing.openedCount + 1
                )
            )
        } else {
            documentDao.upsertDocument(
                PdfDocumentEntity(
                    uriString = uriString,
                    displayName = displayName,
                    fileSizeBytes = fileSizeBytes,
                    pageCount = pageCount,
                    lastOpenedPage = 0,
                    lastOpenedAt = openedAt,
                    openedCount = 1
                )
            )
        }
    }

    suspend fun markDocumentOpened(uriString: String, openedAt: Long = System.currentTimeMillis()) {
        documentDao.markOpened(uriString = uriString, timestamp = openedAt)
    }

    suspend fun updateReadingProgress(uriString: String, pageIndex: Int) {
        documentDao.updateReadingProgress(
            uriString = uriString,
            pageIndex = pageIndex,
            timestamp = System.currentTimeMillis()
        )
    }

    companion object {
        const val RECENT_DOCUMENTS_LIMIT = 5
    }

    suspend fun togglePinned(uriString: String, currentlyPinned: Boolean) {
        documentDao.updatePinned(uriString, !currentlyPinned)
    }

    suspend fun toggleFavorite(uriString: String, currentlyFavorite: Boolean) {
        documentDao.updateFavorite(uriString, !currentlyFavorite)
    }

    suspend fun renameDocument(uriString: String, newDisplayName: String) {
        documentDao.updateDisplayName(uriString, newDisplayName)
    }

    suspend fun updateDocumentMetrics(uriString: String, pageCount: Int, fileSizeBytes: Long) {
        documentDao.updateDocumentMetrics(uriString, pageCount, fileSizeBytes)
    }

    suspend fun saveCachedSummary(uriString: String, summary: PdfSummary) {
        documentDao.updateCachedSummary(
            uriString = uriString,
            summaryJson = summary.toJsonString(),
            timestamp = System.currentTimeMillis()
        )
    }

    suspend fun deleteDocument(uriString: String) {
        bookmarkDao.deleteAllForDocument(uriString)
        documentDao.deleteDocument(uriString)
    }

    suspend fun toggleBookmark(uriString: String, pageIndex: Int, currentlyBookmarked: Boolean) {
        if (currentlyBookmarked) {
            bookmarkDao.deleteBookmark(uriString, pageIndex)
        } else {
            bookmarkDao.upsertBookmark(
                PdfBookmarkEntity(
                    documentUri = uriString,
                    pageIndex = pageIndex,
                    label = "Page ${pageIndex + 1}"
                )
            )
        }
    }
}
