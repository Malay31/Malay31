package com.example.ui.state

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.PdfAiRepository
import com.example.ai.SummaryStyle
import com.example.data.FolioDatabase
import com.example.data.PdfBookmarkEntity
import com.example.data.PdfLibraryRepository
import com.example.data.PdfSummary
import com.example.pdf.PdfEditorEngine
import com.example.pdf.PdfEngine
import com.example.pdf.PdfPageEditData
import com.example.pdf.PdfPageSize
import com.example.pdf.PdfPaperTemplate
import com.example.pdf.PdfStrokeAnnotation
import com.example.pdf.PdfTextAnnotation
import com.google.firebase.ai.Chat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val TAG = "ReaderViewModel"

sealed interface DocumentLoadState {
    data object Loading : DocumentLoadState
    data class Ready(
        val uriString: String,
        val displayName: String,
        val fileSizeBytes: Long,
        val pageCount: Int,
        val pageSizes: List<PdfPageSize>,
        val initialPage: Int
    ) : DocumentLoadState
    data class Error(val message: String) : DocumentLoadState
}

sealed interface SummaryUiState {
    data object Idle : SummaryUiState
    data object Loading : SummaryUiState
    data class Success(val summary: PdfSummary, val isCached: Boolean = false) : SummaryUiState
    data class Error(val message: String) : SummaryUiState
}

data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false
)

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isSending: Boolean = false,
    val isInitializing: Boolean = false,
    val errorMessage: String? = null
)

class ReaderViewModel(application: Application) : AndroidViewModel(application) {

    private val database = FolioDatabase.getInstance(application)
    private val repository = PdfLibraryRepository(
        documentDao = database.pdfDocumentDao(),
        bookmarkDao = database.pdfBookmarkDao()
    )
    private val pdfEngine = PdfEngine(application)
    private val pdfEditorEngine = PdfEditorEngine(application)
    private val aiRepository = PdfAiRepository()

    private val _documentState = MutableStateFlow<DocumentLoadState>(DocumentLoadState.Loading)
    val documentState: StateFlow<DocumentLoadState> = _documentState.asStateFlow()

    private val _currentPageIndex = MutableStateFlow(0)
    val currentPageIndex: StateFlow<Int> = _currentPageIndex.asStateFlow()

    private val _isFavorite = MutableStateFlow(false)
    val isFavorite: StateFlow<Boolean> = _isFavorite.asStateFlow()

    private val _pdfReloadVersion = MutableStateFlow(0)
    val pdfReloadVersion: StateFlow<Int> = _pdfReloadVersion.asStateFlow()

    private val _editState = MutableStateFlow(PdfEditUiState())
    val editState: StateFlow<PdfEditUiState> = _editState.asStateFlow()

    private val _bookmarks = MutableStateFlow<List<PdfBookmarkEntity>>(emptyList())
    val bookmarks: StateFlow<List<PdfBookmarkEntity>> = _bookmarks.asStateFlow()

    private val _summaryState = MutableStateFlow<SummaryUiState>(SummaryUiState.Idle)
    val summaryState: StateFlow<SummaryUiState> = _summaryState.asStateFlow()

    private val _summaryStyle = MutableStateFlow(SummaryStyle.EXECUTIVE)
    val summaryStyle: StateFlow<SummaryStyle> = _summaryStyle.asStateFlow()

    private val _summarizeFullDoc = MutableStateFlow(true)
    val summarizeFullDoc: StateFlow<Boolean> = _summarizeFullDoc.asStateFlow()

    private val _chatState = MutableStateFlow(ChatUiState())
    val chatState: StateFlow<ChatUiState> = _chatState.asStateFlow()

    private var activeUriString: String? = null
    private var activeChatSession: Chat? = null
    private var bookmarkObserverJob: Job? = null
    private var documentObserverJob: Job? = null
    private var editPageRenderJob: Job? = null

    fun openDocument(uriString: String) {
        if (activeUriString == uriString && _documentState.value is DocumentLoadState.Ready) {
            viewModelScope.launch {
                repository.markDocumentOpened(uriString)
            }
            return
        }
        activeUriString = uriString
        activeChatSession = null
        _editState.value = PdfEditUiState()
        _isFavorite.value = false
        _chatState.value = ChatUiState()
        _summaryState.value = SummaryUiState.Idle
        _documentState.value = DocumentLoadState.Loading

        viewModelScope.launch {
            try {
                val uri = Uri.parse(uriString)
                val opened = pdfEngine.openPdf(uri)

                val existingDoc = database.pdfDocumentDao().getDocumentByUri(uriString)
                val resumePage = (existingDoc?.lastOpenedPage ?: 0)
                    .coerceIn(0, (opened.pageCount - 1).coerceAtLeast(0))

                repository.recordOpenedDocument(
                    uriString = opened.uriString,
                    displayName = opened.displayName,
                    fileSizeBytes = opened.fileSizeBytes,
                    pageCount = opened.pageCount
                )

                _currentPageIndex.value = resumePage
                _documentState.value = DocumentLoadState.Ready(
                    uriString = opened.uriString,
                    displayName = opened.displayName,
                    fileSizeBytes = opened.fileSizeBytes,
                    pageCount = opened.pageCount,
                    pageSizes = opened.pageSizes,
                    initialPage = resumePage
                )

                // Restore cached summary if available
                existingDoc?.cachedSummaryJson?.let { raw ->
                    runCatching { PdfSummary.fromJsonString(raw) }.getOrNull()?.let { cached ->
                        _summaryState.value = SummaryUiState.Success(cached, isCached = true)
                    }
                }

                observeDocumentMetadata(uriString)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                Log.e(TAG, "Permission error opening PDF", e)
                _documentState.value = DocumentLoadState.Error(
                    "Access to this file expired. Please re-open it from your device storage."
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to open PDF", e)
                _documentState.value = DocumentLoadState.Error(
                    e.localizedMessage ?: "Unable to open this PDF file."
                )
            }
        }
    }

    private fun observeDocumentMetadata(uriString: String) {
        bookmarkObserverJob?.cancel()
        bookmarkObserverJob = viewModelScope.launch {
            repository.observeBookmarks(uriString).collectLatest { list ->
                _bookmarks.value = list
            }
        }
        documentObserverJob?.cancel()
        documentObserverJob = viewModelScope.launch {
            repository.observeDocument(uriString).collectLatest { entity ->
                if (entity != null) {
                    _isFavorite.value = entity.isFavorite
                    val ready = _documentState.value as? DocumentLoadState.Ready
                    if (ready != null && ready.displayName != entity.displayName) {
                        _documentState.value = ready.copy(displayName = entity.displayName)
                    }
                    if (entity.cachedSummaryJson != null && _summaryState.value is SummaryUiState.Idle) {
                        runCatching { PdfSummary.fromJsonString(entity.cachedSummaryJson) }
                            .getOrNull()
                            ?.let { cached ->
                                _summaryState.value = SummaryUiState.Success(cached, isCached = true)
                            }
                    }
                }
            }
        }
    }

    fun toggleFavorite() {
        val ready = _documentState.value as? DocumentLoadState.Ready ?: return
        val current = _isFavorite.value
        _isFavorite.value = !current
        viewModelScope.launch {
            repository.toggleFavorite(ready.uriString, current)
        }
    }

    fun renameActiveDocument(rawNewName: String) {
        val ready = _documentState.value as? DocumentLoadState.Ready ?: return
        val clean = rawNewName.trim()
        if (clean.isEmpty()) return
        val normalized = if (clean.endsWith(".pdf", ignoreCase = true)) clean else "$clean.pdf"
        _documentState.value = ready.copy(displayName = normalized)
        viewModelScope.launch {
            repository.renameDocument(ready.uriString, normalized)
        }
    }

    fun enterEditMode() {
        val ready = _documentState.value as? DocumentLoadState.Ready ?: return
        val startPage = _currentPageIndex.value.coerceIn(0, ready.pageCount - 1)
        _editState.value = PdfEditUiState(
            isEditMode = true,
            editingPageIndex = startPage
        )
        loadEditPageBitmap(startPage)
    }

    fun exitEditMode() {
        editPageRenderJob?.cancel()
        _editState.value = PdfEditUiState()
    }

    fun selectEditPage(pageIndex: Int) {
        val ready = _documentState.value as? DocumentLoadState.Ready ?: return
        val maxIdx = (_editState.value.totalPageCount(ready.pageCount) - 1).coerceAtLeast(0)
        val clamped = pageIndex.coerceIn(0, maxIdx)
        _editState.update { it.copy(editingPageIndex = clamped, editErrorMessage = null) }
        loadEditPageBitmap(clamped)
    }

    fun addBlankPageInEditor(template: PdfPaperTemplate) {
        val ready = _documentState.value as? DocumentLoadState.Ready ?: return
        val newIndex = _editState.value.totalPageCount(ready.pageCount)
        _editState.update {
            it.copy(
                addedPagesTemplates = it.addedPagesTemplates + template,
                editingPageIndex = newIndex,
                currentPageBitmap = null,
                isLoadingPageBitmap = false
            )
        }
    }

    private fun loadEditPageBitmap(pageIndex: Int) {
        val ready = _documentState.value as? DocumentLoadState.Ready ?: return
        if (pageIndex >= ready.pageCount) {
            _editState.update { it.copy(currentPageBitmap = null, isLoadingPageBitmap = false) }
            return
        }
        editPageRenderJob?.cancel()
        editPageRenderJob = viewModelScope.launch {
            _editState.update { it.copy(isLoadingPageBitmap = true) }
            val bmp = pdfEngine.renderPage(ready.uriString, pageIndex, 1400)
            _editState.update { it.copy(currentPageBitmap = bmp, isLoadingPageBitmap = false) }
        }
    }

    private fun pushPageEditUpdate(pageIndex: Int, transform: (PdfPageEditData) -> PdfPageEditData) {
        _editState.update { state ->
            val current = state.editsByPage[pageIndex] ?: PdfPageEditData()
            val updated = transform(current)
            val history = state.undoHistoryByPage[pageIndex].orEmpty() + current
            state.copy(
                editsByPage = state.editsByPage + (pageIndex to updated),
                undoHistoryByPage = state.undoHistoryByPage + (pageIndex to history.takeLast(20))
            )
        }
    }

    fun addStrokeToEditPage(pageIndex: Int, stroke: PdfStrokeAnnotation) {
        if (stroke.points.isEmpty()) return
        pushPageEditUpdate(pageIndex) { it.copy(strokes = it.strokes + stroke) }
    }

    fun addTextNoteToEditPage(pageIndex: Int, textNote: PdfTextAnnotation) {
        if (textNote.text.isBlank()) return
        pushPageEditUpdate(pageIndex) { it.copy(textNotes = it.textNotes + textNote) }
    }

    fun updateTextNotePosition(pageIndex: Int, noteId: String, newXRatio: Float, newYRatio: Float) {
        _editState.update { state ->
            val current = state.editsByPage[pageIndex] ?: return@update state
            val updatedNotes = current.textNotes.map { note ->
                if (note.id == noteId) {
                    note.copy(
                        xRatio = newXRatio.coerceIn(0.02f, 0.85f),
                        yRatio = newYRatio.coerceIn(0.02f, 0.90f)
                    )
                } else note
            }
            state.copy(editsByPage = state.editsByPage + (pageIndex to current.copy(textNotes = updatedNotes)))
        }
    }

    fun updateTextNoteContent(
        pageIndex: Int,
        noteId: String,
        newText: String,
        colorArgb: Int,
        fontSizeRatio: Float
    ) {
        val clean = newText.trim()
        if (clean.isEmpty()) {
            deleteTextNote(pageIndex, noteId)
            return
        }
        pushPageEditUpdate(pageIndex) { data ->
            data.copy(
                textNotes = data.textNotes.map { note ->
                    if (note.id == noteId) {
                        note.copy(text = clean, colorArgb = colorArgb, fontSizeRatio = fontSizeRatio)
                    } else note
                }
            )
        }
    }

    fun deleteTextNote(pageIndex: Int, noteId: String) {
        pushPageEditUpdate(pageIndex) { data ->
            data.copy(textNotes = data.textNotes.filterNot { it.id == noteId })
        }
    }

    fun undoLastEditOnPage(pageIndex: Int) {
        _editState.update { state ->
            val history = state.undoHistoryByPage[pageIndex].orEmpty()
            if (history.isEmpty()) return@update state
            val previous = history.last()
            state.copy(
                editsByPage = state.editsByPage + (pageIndex to previous),
                undoHistoryByPage = state.undoHistoryByPage + (pageIndex to history.dropLast(1))
            )
        }
    }

    fun clearEditsOnPage(pageIndex: Int) {
        pushPageEditUpdate(pageIndex) { PdfPageEditData() }
    }

    fun saveEditedPdf(
        saveAsCopy: Boolean = false,
        onSuccess: (message: String, targetPage: Int, newUriIfCopied: Uri?) -> Unit
    ) {
        val ready = _documentState.value as? DocumentLoadState.Ready ?: return
        val currentEdit = _editState.value
        if (currentEdit.isSaving) return

        viewModelScope.launch {
            _editState.update { it.copy(isSaving = true, editErrorMessage = null) }
            try {
                pdfEngine.close()
                val saved = pdfEditorEngine.saveEditedPdf(
                    sourceUriString = ready.uriString,
                    displayName = ready.displayName,
                    addedPagesTemplates = currentEdit.addedPagesTemplates,
                    editsByPage = currentEdit.editsByPage,
                    saveAsCopy = saveAsCopy
                )

                val reopened = pdfEngine.openPdf(Uri.parse(saved.uriString))
                val targetPage = currentEdit.editingPageIndex.coerceIn(0, (reopened.pageCount - 1).coerceAtLeast(0))

                if (saved.replacedInPlace) {
                    repository.updateDocumentMetrics(
                        uriString = saved.uriString,
                        pageCount = reopened.pageCount,
                        fileSizeBytes = saved.fileSizeBytes
                    )
                } else {
                    repository.recordOpenedDocument(
                        uriString = saved.uriString,
                        displayName = saved.displayName,
                        fileSizeBytes = saved.fileSizeBytes,
                        pageCount = reopened.pageCount
                    )
                }

                activeUriString = saved.uriString
                activeChatSession = null
                _currentPageIndex.value = targetPage
                _documentState.value = DocumentLoadState.Ready(
                    uriString = reopened.uriString,
                    displayName = saved.displayName,
                    fileSizeBytes = saved.fileSizeBytes,
                    pageCount = reopened.pageCount,
                    pageSizes = reopened.pageSizes,
                    initialPage = targetPage
                )
                _editState.value = PdfEditUiState()
                _pdfReloadVersion.update { it + 1 }

                if (!saved.replacedInPlace) {
                    observeDocumentMetadata(saved.uriString)
                }
                val notice = if (saved.replacedInPlace) "Saved edits to PDF" else "Saved edited copy"
                onSuccess(notice, targetPage, if (saved.replacedInPlace) null else Uri.parse(saved.uriString))
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save edited PDF", e)
                runCatching { pdfEngine.openPdf(Uri.parse(ready.uriString)) }
                _editState.update {
                    it.copy(
                        isSaving = false,
                        editErrorMessage = e.localizedMessage ?: "Failed to save changes to PDF."
                    )
                }
            }
        }
    }

    fun onRenderError(message: String) {
        _documentState.value = DocumentLoadState.Error(message)
    }

    suspend fun loadPageThumbnail(uriString: String, pageIndex: Int): Bitmap? {
        return pdfEngine.renderThumbnail(uriString, pageIndex)
    }

    fun onPageVisible(pageIndex: Int) {
        val ready = _documentState.value as? DocumentLoadState.Ready ?: return
        val clamped = pageIndex.coerceIn(0, ready.pageCount - 1)
        if (_currentPageIndex.value != clamped) {
            _currentPageIndex.value = clamped
            viewModelScope.launch {
                repository.updateReadingProgress(ready.uriString, clamped)
            }
        }
    }

    fun toggleBookmarkOnCurrentPage() {
        val ready = _documentState.value as? DocumentLoadState.Ready ?: return
        val page = _currentPageIndex.value
        val isBookmarked = _bookmarks.value.any { it.pageIndex == page }
        viewModelScope.launch {
            repository.toggleBookmark(ready.uriString, page, isBookmarked)
        }
    }

    fun setSummaryStyle(style: SummaryStyle) {
        _summaryStyle.value = style
    }

    fun setSummarizeFullDoc(fullDoc: Boolean) {
        _summarizeFullDoc.value = fullDoc
    }

    fun generateSummary() {
        val ready = _documentState.value as? DocumentLoadState.Ready ?: return
        val fullDoc = _summarizeFullDoc.value
        val style = _summaryStyle.value
        val pageIdx = _currentPageIndex.value

        viewModelScope.launch {
            _summaryState.value = SummaryUiState.Loading
            try {
                val payload = pdfEngine.prepareAiPayload(
                    uriString = ready.uriString,
                    currentPageIndex = pageIdx,
                    fullDocument = fullDoc
                )
                val summary = aiRepository.summarize(
                    documentName = ready.displayName,
                    payload = payload,
                    style = style
                )
                if (fullDoc) {
                    repository.saveCachedSummary(ready.uriString, summary)
                }
                _summaryState.value = SummaryUiState.Success(summary, isCached = false)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Summary generation timed out", e)
                _summaryState.value = SummaryUiState.Error(
                    "Summarization timed out after 60 seconds. Try summarizing just the current page or retrying."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Summary generation failed", e)
                _summaryState.value = SummaryUiState.Error(
                    e.localizedMessage ?: "Failed to summarize this PDF."
                )
            }
        }
    }

    fun sendChatMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return
        val ready = _documentState.value as? DocumentLoadState.Ready ?: return
        if (_chatState.value.isSending || _chatState.value.isInitializing) return

        val userMsgId = "u_${System.currentTimeMillis()}"
        val modelMsgId = "m_${System.currentTimeMillis() + 1}"

        viewModelScope.launch {
            _chatState.update { state ->
                state.copy(
                    messages = state.messages +
                        ChatMessage(id = userMsgId, isUser = true, text = prompt) +
                        ChatMessage(id = modelMsgId, isUser = false, text = "", isStreaming = true),
                    isSending = true,
                    isInitializing = activeChatSession == null,
                    errorMessage = null
                )
            }

            try {
                val session = activeChatSession ?: run {
                    val payload = pdfEngine.prepareAiPayload(
                        uriString = ready.uriString,
                        currentPageIndex = _currentPageIndex.value,
                        fullDocument = true
                    )
                    aiRepository.startDocumentChat(ready.displayName, payload).also {
                        activeChatSession = it
                    }
                }

                _chatState.update { it.copy(isInitializing = false) }

                val accumulated = StringBuilder()
                withTimeout(60_000L) {
                    aiRepository.sendMessageStream(session, prompt).collect { chunk ->
                        accumulated.append(chunk)
                        val partial = accumulated.toString()
                        _chatState.update { state ->
                            state.copy(
                                messages = state.messages.map { msg ->
                                    if (msg.id == modelMsgId) {
                                        msg.copy(text = partial, isStreaming = true)
                                    } else {
                                        msg
                                    }
                                }
                            )
                        }
                    }
                }

                val finalReply = accumulated.toString().ifBlank {
                    "I could not generate an answer for that question."
                }
                _chatState.update { state ->
                    state.copy(
                        isSending = false,
                        messages = state.messages.map { msg ->
                            if (msg.id == modelMsgId) {
                                msg.copy(text = finalReply, isStreaming = false)
                            } else {
                                msg
                            }
                        }
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat response timed out", e)
                handleChatFailure(modelMsgId, "Response timed out after 60 seconds. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat failed", e)
                handleChatFailure(modelMsgId, e.localizedMessage ?: "Failed to generate a response.")
            }
        }
    }

    private fun handleChatFailure(modelMsgId: String, errorText: String) {
        _chatState.update { state ->
            state.copy(
                isSending = false,
                isInitializing = false,
                errorMessage = errorText,
                messages = state.messages.filterNot { it.id == modelMsgId && it.text.isBlank() }
                    .map { msg ->
                        if (msg.id == modelMsgId) msg.copy(isStreaming = false) else msg
                    }
            )
        }
    }

    fun resetChat() {
        activeChatSession = null
        _chatState.value = ChatUiState()
    }

    fun dismissChatError() {
        _chatState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        viewModelScope.launch {
            pdfEngine.close()
        }
    }
}
