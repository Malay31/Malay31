package com.example.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PdfPageSize(
    val width: Int,
    val height: Int
)

data class PdfOpenResult(
    val uriString: String,
    val displayName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val pageSizes: List<PdfPageSize>
)

sealed interface PdfAiPayload {
    data class PdfBytes(val bytes: ByteArray, val scopeNote: String) : PdfAiPayload
    data class PageBitmaps(val pages: List<Pair<Int, Bitmap>>, val scopeNote: String) : PdfAiPayload
}

class PdfEngine(private val context: Context) {

    private val renderMutex = Mutex()

    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val cacheSizeKb = min(24 * 1024, maxMemoryKb / 8)
    private val bitmapCache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int {
            return bitmap.byteCount / 1024
        }
    }

    private var activeUri: String? = null
    private var activePfd: ParcelFileDescriptor? = null
    private var activeRenderer: PdfRenderer? = null

    suspend fun openPdf(uri: Uri): PdfOpenResult = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            closeInternal()

            val metadata = readMetadata(uri)
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                ?: throw IllegalStateException("Unable to open PDF file from storage.")
            val renderer = try {
                PdfRenderer(pfd)
            } catch (e: Exception) {
                pfd.close()
                throw IllegalStateException("This file could not be opened as a valid PDF.", e)
            }

            if (renderer.pageCount <= 0) {
                renderer.close()
                pfd.close()
                throw IllegalStateException("This PDF contains no pages.")
            }

            val sizes = buildList(renderer.pageCount) {
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        add(PdfPageSize(width = max(1, page.width), height = max(1, page.height)))
                    }
                }
            }

            activeUri = uri.toString()
            activePfd = pfd
            activeRenderer = renderer

            PdfOpenResult(
                uriString = uri.toString(),
                displayName = metadata.first,
                fileSizeBytes = metadata.second,
                pageCount = renderer.pageCount,
                pageSizes = sizes
            )
        }
    }

    suspend fun renderThumbnail(
        uriString: String,
        pageIndex: Int,
        targetWidthPx: Int = 240
    ): Bitmap? = renderPage(uriString, pageIndex, targetWidthPx)

    suspend fun renderPage(
        uriString: String,
        pageIndex: Int,
        targetWidthPx: Int
    ): Bitmap? = withContext(Dispatchers.IO) {
        val clampedWidth = targetWidthPx.coerceIn(160, 2200)
        val cacheKey = "$uriString#$pageIndex#$clampedWidth"
        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        renderMutex.withLock {
            if (activeUri != uriString || activeRenderer == null) {
                return@withContext null
            }
            val renderer = activeRenderer ?: return@withContext null
            if (pageIndex < 0 || pageIndex >= renderer.pageCount) return@withContext null

            val bitmapConfig = if (clampedWidth <= 320) {
                Bitmap.Config.RGB_565
            } else {
                Bitmap.Config.ARGB_8888
            }
            val bitmap = renderer.openPage(pageIndex).use { page ->
                val aspectRatio = page.height.toFloat() / max(1, page.width).toFloat()
                val renderHeight = max(1, (clampedWidth * aspectRatio).roundToInt())
                Bitmap.createBitmap(clampedWidth, renderHeight, bitmapConfig).apply {
                    Canvas(this).drawColor(Color.WHITE)
                    page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
            bitmapCache.put(cacheKey, bitmap)
            bitmap
        }
    }

    suspend fun prepareAiPayload(
        uriString: String,
        currentPageIndex: Int,
        fullDocument: Boolean
    ): PdfAiPayload = withContext(Dispatchers.IO) {
        val uri = Uri.parse(uriString)
        if (!fullDocument) {
            val bitmap = renderPageForAi(uriString, currentPageIndex)
                ?: throw IllegalStateException("Could not render page ${currentPageIndex + 1} for analysis.")
            return@withContext PdfAiPayload.PageBitmaps(
                pages = listOf(currentPageIndex to bitmap),
                scopeNote = "Page ${currentPageIndex + 1}"
            )
        }

        // Check raw file size first; inline PDF up to 14 MB (under 20 MB Firebase AI limit)
        val rawBytes = readBytesWithinLimit(uri, MAX_INLINE_PDF_BYTES)
        if (rawBytes != null) {
            return@withContext PdfAiPayload.PdfBytes(
                bytes = rawBytes,
                scopeNote = "Full Document"
            )
        }

        // Fallback for very large PDFs (>14 MB): sample up to 10 key pages as bitmaps
        renderMutex.withLock {
            val renderer = activeRenderer
                ?: throw IllegalStateException("PDF is not open.")
            val totalPages = renderer.pageCount
            val indices = selectSampledPageIndices(totalPages, currentPageIndex, maxPages = 10)
            val renderedPages = indices.map { idx ->
                val bmp = renderer.openPage(idx).use { page ->
                    val targetWidth = 1080
                    val ratio = page.height.toFloat() / max(1, page.width).toFloat()
                    val targetHeight = max(1, (targetWidth * ratio).roundToInt())
                    Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888).apply {
                        Canvas(this).drawColor(Color.WHITE)
                        page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    }
                }
                idx to bmp
            }
            PdfAiPayload.PageBitmaps(
                pages = renderedPages,
                scopeNote = "Sampled ${renderedPages.size} of $totalPages pages"
            )
        }
    }

    private suspend fun renderPageForAi(uriString: String, pageIndex: Int): Bitmap? {
        return renderMutex.withLock {
            if (activeUri != uriString) return@withLock null
            val renderer = activeRenderer ?: return@withLock null
            if (pageIndex < 0 || pageIndex >= renderer.pageCount) return@withLock null
            renderer.openPage(pageIndex).use { page ->
                val targetWidth = 1400
                val ratio = page.height.toFloat() / max(1, page.width).toFloat()
                val targetHeight = max(1, (targetWidth * ratio).roundToInt())
                Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888).apply {
                    Canvas(this).drawColor(Color.WHITE)
                    page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                }
            }
        }
    }

    private fun readBytesWithinLimit(uri: Uri, limitBytes: Int): ByteArray? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(16 * 1024)
                val out = ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > limitBytes) {
                        return null
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun selectSampledPageIndices(
        totalPages: Int,
        currentPage: Int,
        maxPages: Int
    ): List<Int> {
        if (totalPages <= maxPages) return (0 until totalPages).toList()
        val chosen = linkedSetOf(0, currentPage.coerceIn(0, totalPages - 1), totalPages - 1)
        val step = (totalPages - 1).toFloat() / (maxPages - 1).toFloat()
        for (i in 0 until maxPages) {
            chosen.add((i * step).roundToInt().coerceIn(0, totalPages - 1))
        }
        return chosen.take(maxPages).sorted()
    }

    fun readMetadata(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Document.pdf"
        var size = 0L
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex >= 0) {
                        cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }?.let { name = it }
                    }
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        size = cursor.getLong(sizeIndex)
                    }
                }
            }
        } catch (_: Exception) {
            // Fall back to URI segment
        }
        return name to size
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            closeInternal()
        }
    }

    private fun closeInternal() {
        try {
            activeRenderer?.close()
        } catch (_: Exception) {
        }
        try {
            activePfd?.close()
        } catch (_: Exception) {
        }
        activeRenderer = null
        activePfd = null
        activeUri = null
        bitmapCache.evictAll()
    }

    companion object {
        private const val MAX_INLINE_PDF_BYTES = 14 * 1024 * 1024
    }
}
