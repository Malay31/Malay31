package com.example.ui.state

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.PdfAiRepository
import com.example.data.FolioDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil

data class StartupUiState(
    val progress: Float = 0f,
    val remainingSeconds: Int = 10,
    val statusMessage: String = "Opening your local reading desk…",
    val isReady: Boolean = false
)

class StartupViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(StartupUiState())
    val uiState: StateFlow<StartupUiState> = _uiState.asStateFlow()

    init {
        startWarmup()
    }

    private fun startWarmup() {
        viewModelScope.launch {
            val app = getApplication<Application>()

            // Run real pre-warming tasks concurrently on background threads so
            // Room, file permissions, cache cleanup, and AI summary tools are ready
            // before the user enters the reading workspace.
            val warmupJob = async(Dispatchers.IO) {
                runCatching {
                    val db = FolioDatabase.getInstance(app)
                    db.pdfDocumentDao().observeAllDocuments().first()
                }
                runCatching {
                    app.contentResolver.persistedUriPermissions
                    val cutoff = System.currentTimeMillis() - CACHE_MAX_AGE_MS
                    app.cacheDir.listFiles()?.forEach { file ->
                        if (file.isFile && file.name.endsWith(".pdf") && file.lastModified() < cutoff) {
                            file.delete()
                        }
                    }
                }
                runCatching {
                    PdfAiRepository().warmUp()
                }
                runCatching {
                    // Pre-decode launcher badge resource into memory cache
                    app.resources.getDrawable(com.example.R.drawable.pdf_badge, app.theme)
                }
            }

            val startTimeMs = SystemClock.elapsedRealtime()
            while (true) {
                val elapsedMs = SystemClock.elapsedRealtime() - startTimeMs
                val rawProgress = (elapsedMs.toFloat() / STARTUP_DURATION_MS.toFloat()).coerceIn(0f, 1f)
                val remainingMs = (STARTUP_DURATION_MS - elapsedMs).coerceAtLeast(0L)
                val remainingSec = ceil(remainingMs / 1000.0).toInt().coerceIn(0, 10)

                val message = when {
                    rawProgress < 0.28f -> "Opening your local reading desk…"
                    rawProgress < 0.58f -> "Indexing saved PDFs & permissions…"
                    rawProgress < 0.85f -> "Warming up PDF renderer…"
                    else -> "Finalizing smooth workspace…"
                }

                _uiState.value = StartupUiState(
                    progress = rawProgress,
                    remainingSeconds = remainingSec,
                    statusMessage = message,
                    isReady = false
                )

                if (elapsedMs >= STARTUP_DURATION_MS && warmupJob.isCompleted) {
                    break
                }
                delay(16L)
            }

            withContext(Dispatchers.IO) {
                warmupJob.await()
            }

            _uiState.value = StartupUiState(
                progress = 1f,
                remainingSeconds = 0,
                statusMessage = "Ready",
                isReady = true
            )
        }
    }

    companion object {
        const val STARTUP_DURATION_MS = 10_000L
        private const val CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1000L
    }
}
