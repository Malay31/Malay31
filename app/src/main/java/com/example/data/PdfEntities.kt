package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "pdf_documents")
data class PdfDocumentEntity(
    @PrimaryKey val uriString: String,
    val displayName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val lastOpenedPage: Int = 0,
    val lastOpenedAt: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val cachedSummaryJson: String? = null,
    val cachedSummaryAt: Long? = null,
    val openedCount: Int = 0,
    val isFavorite: Boolean = false
)

@Entity(
    tableName = "pdf_bookmarks",
    indices = [Index(value = ["documentUri", "pageIndex"], unique = true)]
)
data class PdfBookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentUri: String,
    val pageIndex: Int,
    val label: String,
    val createdAt: Long = System.currentTimeMillis()
)
