package com.example.ui.state

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FolioDatabase
import com.example.data.PdfDocumentEntity
import com.example.data.PdfLibraryRepository
import com.example.pdf.NewPdfPageDraft
import com.example.pdf.PdfEditorEngine
import com.example.pdf.PdfEngine
import com.example.pdf.PdfPageFormat
import com.example.pdf.PdfPaperTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

data class LibraryUiState(
    val documents: List<PdfDocumentEntity> = emptyList(),
    val recentDocuments: List<PdfDocumentEntity> = emptyList(),
    val searchQuery: String = "",
    val favoritesOnly: Boolean = false,
    val favoriteCount: Int = 0,
    val isImporting: Boolean = false,
    val isCreatingPdf: Boolean = false,
    val importStatusMessage: String? = null,
    val lastImportedUri: String? = null,
    val errorMessage: String? = null
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val database = FolioDatabase.getInstance(application)
    private val repository = PdfLibraryRepository(
        documentDao = database.pdfDocumentDao(),
        bookmarkDao = database.pdfBookmarkDao()
    )
    private val pdfEngine = PdfEngine(application)
    private val pdfEditorEngine = PdfEditorEngine(application)

    private val _searchQuery = MutableStateFlow("")
    private val _favoritesOnly = MutableStateFlow(false)
    private val _isImporting = MutableStateFlow(false)
    private val _isCreatingPdf = MutableStateFlow(false)
    private val _importNotice = MutableStateFlow<Pair<String, String>?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<LibraryUiState> = combine(
        combine(repository.allDocuments, repository.observeRecentDocuments()) { docs, recent ->
            docs to recent
        },
        combine(_searchQuery, _favoritesOnly) { query, favOnly ->
            query to favOnly
        },
        combine(_isImporting, _isCreatingPdf) { importing, creating ->
            importing to creating
        },
        _importNotice,
        _errorMessage
    ) { (docs, recent), (query, favOnly), (importing, creating), notice, error ->
        val trimmed = query.trim()
        val favoriteCount = docs.count { it.isFavorite }
        val filtered = docs.filter { doc ->
            val matchesQuery = trimmed.isEmpty() || doc.displayName.contains(trimmed, ignoreCase = true)
            val matchesFavorite = !favOnly || doc.isFavorite
            matchesQuery && matchesFavorite
        }
        val filteredRecent = if (favOnly) {
            recent.filter { it.isFavorite }
        } else {
            recent
        }
        LibraryUiState(
            documents = filtered,
            recentDocuments = filteredRecent,
            searchQuery = query,
            favoritesOnly = favOnly,
            favoriteCount = favoriteCount,
            isImporting = importing,
            isCreatingPdf = creating,
            importStatusMessage = notice?.first,
            lastImportedUri = notice?.second,
            errorMessage = error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = LibraryUiState()
    )

    private val _allDocumentCount = repository.allDocuments
        .combine(_searchQuery) { docs, _ -> docs.size }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val totalLibraryCount: StateFlow<Int> = _allDocumentCount

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun setFavoritesOnly(favoritesOnly: Boolean) {
        _favoritesOnly.value = favoritesOnly
    }

    fun persistUriPermission(uri: Uri) {
        runCatching {
            getApplication<Application>().contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    fun importPdf(
        uri: Uri,
        openAfterImport: Boolean,
        onReadyToOpen: (Uri) -> Unit
    ) {
        viewModelScope.launch {
            _isImporting.value = true
            _errorMessage.value = null
            try {
                persistUriPermission(uri)
                val app = getApplication<Application>()
                val result = withContext(Dispatchers.IO) {
                    val (displayName, _) = pdfEngine.readMetadata(uri)
                    val importedDir = File(app.filesDir, "imported_pdfs").apply { mkdirs() }
                    val safeFileName = buildImportedFileName(displayName, uri)
                    val destFile = File(importedDir, safeFileName)

                    val inputStream = app.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Could not read the selected PDF file.")
                    inputStream.use { input ->
                        FileOutputStream(destFile).use { output ->
                            input.copyTo(output)
                        }
                    }

                    val localUri = Uri.fromFile(destFile)
                    val opened = try {
                        pdfEngine.openPdf(localUri)
                    } catch (e: Exception) {
                        destFile.delete()
                        throw e
                    } finally {
                        pdfEngine.close()
                    }

                    val normalizedName = if (displayName.endsWith(".pdf", ignoreCase = true)) {
                        displayName
                    } else {
                        "$displayName.pdf"
                    }

                    repository.recordImportedDocument(
                        uriString = localUri.toString(),
                        displayName = normalizedName,
                        fileSizeBytes = destFile.length(),
                        pageCount = opened.pageCount
                    )
                    localUri to normalizedName
                }

                val (importedUri, importedName) = result
                if (openAfterImport) {
                    onReadyToOpen(importedUri)
                } else {
                    _importNotice.value = "Imported \"$importedName\"" to importedUri.toString()
                }
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Failed to import selected PDF."
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun createNewPdf(
        title: String,
        format: PdfPageFormat,
        template: PdfPaperTemplate,
        pages: List<NewPdfPageDraft>,
        openAfterCreate: Boolean,
        onCreated: (Uri) -> Unit
    ) {
        viewModelScope.launch {
            _isCreatingPdf.value = true
            _errorMessage.value = null
            try {
                val created = pdfEditorEngine.createNewPdf(
                    rawTitle = title,
                    format = format,
                    template = template,
                    pages = pages
                )
                repository.recordImportedDocument(
                    uriString = created.uriString,
                    displayName = created.displayName,
                    fileSizeBytes = created.fileSizeBytes,
                    pageCount = created.pageCount
                )
                val createdUri = Uri.parse(created.uriString)
                if (openAfterCreate) {
                    onCreated(createdUri)
                } else {
                    _importNotice.value = "Created \"${created.displayName}\"" to created.uriString
                }
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Failed to create PDF document."
            } finally {
                _isCreatingPdf.value = false
            }
        }
    }

    fun togglePinned(document: PdfDocumentEntity) {
        viewModelScope.launch {
            repository.togglePinned(document.uriString, document.isPinned)
        }
    }

    fun toggleFavorite(document: PdfDocumentEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(document.uriString, document.isFavorite)
        }
    }

    fun renameDocument(document: PdfDocumentEntity, rawNewName: String) {
        val clean = rawNewName.trim()
        if (clean.isEmpty()) return
        val normalized = if (clean.endsWith(".pdf", ignoreCase = true)) clean else "$clean.pdf"
        viewModelScope.launch {
            repository.renameDocument(document.uriString, normalized)
        }
    }

    fun removeDocument(uriString: String) {
        viewModelScope.launch {
            repository.deleteDocument(uriString)
            withContext(Dispatchers.IO) {
                runCatching {
                    val parsed = Uri.parse(uriString)
                    if (parsed.scheme == "file" && parsed.path != null) {
                        File(parsed.path!!).delete()
                    }
                }
            }
        }
    }

    fun clearImportNotice() {
        _importNotice.value = null
    }

    fun clearError() {
        _errorMessage.value = null
    }

    companion object {
        fun buildImportedFileName(displayName: String, uri: Uri): String {
            val base = displayName
                .substringBeforeLast('.')
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .trim('_')
                .ifBlank { "document" }
                .take(48)
            val suffix = abs(uri.toString().hashCode()).toString(16)
            return "${base}_$suffix.pdf"
        }
    }
}
