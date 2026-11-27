package com.example.ui.state

import android.graphics.Bitmap
import com.example.pdf.PdfPageEditData
import com.example.pdf.PdfPaperTemplate

enum class EditToolMode(val label: String) {
    PEN("Pen"),
    HIGHLIGHTER("Highlight"),
    TEXT("Write Text")
}

data class PdfEditUiState(
    val isEditMode: Boolean = false,
    val editingPageIndex: Int = 0,
    val addedPagesTemplates: List<PdfPaperTemplate> = emptyList(),
    val editsByPage: Map<Int, PdfPageEditData> = emptyMap(),
    val undoHistoryByPage: Map<Int, List<PdfPageEditData>> = emptyMap(),
    val currentPageBitmap: Bitmap? = null,
    val isLoadingPageBitmap: Boolean = false,
    val isSaving: Boolean = false,
    val editErrorMessage: String? = null
) {
    fun totalPageCount(originalPageCount: Int): Int = originalPageCount + addedPagesTemplates.size

    fun hasUnsavedChanges(): Boolean {
        if (addedPagesTemplates.isNotEmpty()) return true
        return editsByPage.values.any { it.strokes.isNotEmpty() || it.textNotes.isNotEmpty() }
    }
}
