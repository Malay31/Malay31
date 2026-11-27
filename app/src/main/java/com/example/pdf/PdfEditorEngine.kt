package com.example.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

enum class PdfPaperTemplate(val label: String) {
    BLANK("Blank"),
    LINED("Lined"),
    GRID("Grid"),
    STRUCTURED("Header + Notes")
}

enum class PdfPageFormat(val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4", 595, 842),
    LETTER("US Letter", 612, 792)
}

data class NewPdfPageDraft(
    val id: String,
    val heading: String = "",
    val body: String = ""
)

data class PdfStrokeAnnotation(
    val points: List<Pair<Float, Float>>,
    val colorArgb: Int,
    val strokeWidthRatio: Float,
    val isHighlighter: Boolean
)

data class PdfTextAnnotation(
    val id: String,
    val xRatio: Float,
    val yRatio: Float,
    val text: String,
    val colorArgb: Int,
    val fontSizeRatio: Float
)

data class PdfPageEditData(
    val strokes: List<PdfStrokeAnnotation> = emptyList(),
    val textNotes: List<PdfTextAnnotation> = emptyList()
)

data class CreatedPdfResult(
    val uriString: String,
    val displayName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val replacedInPlace: Boolean = false
)

class PdfEditorEngine(private val context: Context) {

    suspend fun createNewPdf(
        rawTitle: String,
        format: PdfPageFormat,
        template: PdfPaperTemplate,
        pages: List<NewPdfPageDraft>
    ): CreatedPdfResult = withContext(Dispatchers.IO) {
        val cleanTitle = rawTitle.trim().ifBlank { "Untitled Note" }
        val displayName = if (cleanTitle.endsWith(".pdf", ignoreCase = true)) {
            cleanTitle
        } else {
            "$cleanTitle.pdf"
        }

        val importedDir = File(context.filesDir, "imported_pdfs").apply { mkdirs() }
        val fileName = buildUniqueFileName(cleanTitle, importedDir)
        val outFile = File(importedDir, fileName)
        val tmpFile = File(importedDir, "$fileName.tmp")

        val safePages = pages.ifEmpty { listOf(NewPdfPageDraft(id = "p0")) }
        val pdfDocument = PdfDocument()

        try {
            safePages.forEachIndexed { index, draft ->
                val pageInfo = PdfDocument.PageInfo.Builder(
                    format.widthPt,
                    format.heightPt,
                    index + 1
                ).create()
                val page = pdfDocument.startPage(pageInfo)
                val canvas = page.canvas

                drawPaperTemplate(
                    canvas = canvas,
                    width = format.widthPt,
                    height = format.heightPt,
                    template = template
                )

                val marginX = 48f
                var cursorY = 56f
                val contentWidth = (format.widthPt - marginX * 2).roundToInt().coerceAtLeast(100)

                val headingText = draft.heading.trim().ifBlank {
                    if (index == 0) cleanTitle.removeSuffix(".pdf") else ""
                }
                if (headingText.isNotEmpty()) {
                    val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(28, 25, 23)
                        textSize = 20f
                        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                    }
                    val headingLayout = StaticLayout.Builder
                        .obtain(headingText, 0, headingText.length, headingPaint, contentWidth)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(2f, 1.15f)
                        .build()
                    canvas.save()
                    canvas.translate(marginX, cursorY)
                    headingLayout.draw(canvas)
                    canvas.restore()
                    cursorY += headingLayout.height + 12f

                    val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(183, 28, 28)
                        strokeWidth = 1.5f
                    }
                    canvas.drawLine(
                        marginX,
                        cursorY,
                        format.widthPt - marginX,
                        cursorY,
                        dividerPaint
                    )
                    cursorY += 18f
                }

                val bodyText = draft.body.trimEnd()
                if (bodyText.isNotEmpty()) {
                    val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(41, 37, 36)
                        textSize = 12.5f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                    }
                    val bodyLayout = StaticLayout.Builder
                        .obtain(bodyText, 0, bodyText.length, bodyPaint, contentWidth)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(4f, 1.35f)
                        .build()
                    canvas.save()
                    canvas.translate(marginX, cursorY)
                    bodyLayout.draw(canvas)
                    canvas.restore()
                }

                // Footer page indicator
                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(120, 113, 108)
                    textSize = 9.5f
                    textAlign = Paint.Align.RIGHT
                }
                canvas.drawText(
                    "Page ${index + 1} of ${safePages.size}",
                    format.widthPt - marginX,
                    format.heightPt - 28f,
                    footerPaint
                )

                pdfDocument.finishPage(page)
            }

            FileOutputStream(tmpFile).use { output ->
                pdfDocument.writeTo(output)
            }
            if (outFile.exists()) outFile.delete()
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }
        } catch (e: Exception) {
            tmpFile.delete()
            throw e
        } finally {
            pdfDocument.close()
        }

        CreatedPdfResult(
            uriString = Uri.fromFile(outFile).toString(),
            displayName = displayName,
            fileSizeBytes = outFile.length(),
            pageCount = safePages.size,
            replacedInPlace = false
        )
    }

    suspend fun saveEditedPdf(
        sourceUriString: String,
        displayName: String,
        addedPagesTemplates: List<PdfPaperTemplate>,
        editsByPage: Map<Int, PdfPageEditData>,
        saveAsCopy: Boolean = false
    ): CreatedPdfResult = withContext(Dispatchers.IO) {
        val sourceUri = Uri.parse(sourceUriString)
        val importedDir = File(context.filesDir, "imported_pdfs").apply { mkdirs() }

        val sourceFile = if (sourceUri.scheme == "file" && sourceUri.path != null) {
            File(sourceUri.path!!)
        } else {
            null
        }
        val canOverwriteInPlace = !saveAsCopy &&
            sourceFile != null &&
            sourceFile.exists() &&
            sourceFile.parentFile?.canonicalPath == importedDir.canonicalPath

        val destFile = if (canOverwriteInPlace) {
            sourceFile!!
        } else {
            val base = displayName.substringBeforeLast('.').ifBlank { "Edited_Document" }
            File(importedDir, buildUniqueFileName("${base}_edited", importedDir))
        }
        val tmpFile = File(importedDir, "${destFile.name}.${System.currentTimeMillis()}.tmp")

        val pfd = context.contentResolver.openFileDescriptor(sourceUri, "r")
            ?: throw IllegalStateException("Unable to open PDF for editing.")

        val pdfDocument = PdfDocument()
        var totalPagesOut = 0

        try {
            PdfRenderer(pfd).use { renderer ->
                var lastPageW = PdfPageFormat.A4.widthPt
                var lastPageH = PdfPageFormat.A4.heightPt
                val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

                for (pageIdx in 0 until renderer.pageCount) {
                    val pageWidth: Int
                    val pageHeight: Int
                    val pageBitmap: Bitmap

                    renderer.openPage(pageIdx).use { srcPage ->
                        pageWidth = max(1, srcPage.width)
                        pageHeight = max(1, srcPage.height)
                        lastPageW = pageWidth
                        lastPageH = pageHeight

                        val renderScale = (1400f / pageWidth.toFloat()).coerceIn(1.5f, 2.5f)
                        val bmpW = max(1, (pageWidth * renderScale).roundToInt())
                        val bmpH = max(1, (pageHeight * renderScale).roundToInt())
                        pageBitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888).apply {
                            Canvas(this).drawColor(Color.WHITE)
                            srcPage.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        }
                    }

                    val outPageInfo = PdfDocument.PageInfo.Builder(
                        pageWidth,
                        pageHeight,
                        pageIdx + 1
                    ).create()
                    val outPage = pdfDocument.startPage(outPageInfo)
                    val outCanvas = outPage.canvas
                    outCanvas.drawColor(Color.WHITE)
                    outCanvas.drawBitmap(
                        pageBitmap,
                        null,
                        Rect(0, 0, pageWidth, pageHeight),
                        bitmapPaint
                    )
                    pageBitmap.recycle()

                    editsByPage[pageIdx]?.let { pageEdits ->
                        drawPageAnnotations(
                            canvas = outCanvas,
                            pageWidth = pageWidth.toFloat(),
                            pageHeight = pageHeight.toFloat(),
                            edits = pageEdits
                        )
                    }

                    pdfDocument.finishPage(outPage)
                    totalPagesOut++
                }

                // Append any newly added pages
                addedPagesTemplates.forEachIndexed { addIdx, template ->
                    val globalPageIdx = renderer.pageCount + addIdx
                    val outPageInfo = PdfDocument.PageInfo.Builder(
                        lastPageW,
                        lastPageH,
                        globalPageIdx + 1
                    ).create()
                    val outPage = pdfDocument.startPage(outPageInfo)
                    val outCanvas = outPage.canvas

                    drawPaperTemplate(
                        canvas = outCanvas,
                        width = lastPageW,
                        height = lastPageH,
                        template = template
                    )

                    editsByPage[globalPageIdx]?.let { pageEdits ->
                        drawPageAnnotations(
                            canvas = outCanvas,
                            pageWidth = lastPageW.toFloat(),
                            pageHeight = lastPageH.toFloat(),
                            edits = pageEdits
                        )
                    }

                    pdfDocument.finishPage(outPage)
                    totalPagesOut++
                }
            }

            FileOutputStream(tmpFile).use { output ->
                pdfDocument.writeTo(output)
            }
            if (canOverwriteInPlace && destFile.exists()) {
                destFile.delete()
            }
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
        } catch (e: Exception) {
            tmpFile.delete()
            throw e
        } finally {
            pdfDocument.close()
            pfd.close()
        }

        val finalDisplayName = if (saveAsCopy && !canOverwriteInPlace) {
            val base = displayName.substringBeforeLast('.')
            "$base (Edited).pdf"
        } else {
            displayName
        }

        CreatedPdfResult(
            uriString = Uri.fromFile(destFile).toString(),
            displayName = finalDisplayName,
            fileSizeBytes = destFile.length(),
            pageCount = totalPagesOut,
            replacedInPlace = canOverwriteInPlace
        )
    }

    private fun drawPaperTemplate(
        canvas: Canvas,
        width: Int,
        height: Int,
        template: PdfPaperTemplate
    ) {
        canvas.drawColor(Color.WHITE)
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(222, 226, 232)
            strokeWidth = 0.8f
        }
        when (template) {
            PdfPaperTemplate.BLANK -> Unit
            PdfPaperTemplate.LINED -> {
                val marginX = 40f
                var y = 112f
                while (y < height - 48f) {
                    canvas.drawLine(marginX, y, width - marginX, y, linePaint)
                    y += 24f
                }
            }
            PdfPaperTemplate.GRID -> {
                val step = 24f
                var x = 24f
                while (x < width) {
                    canvas.drawLine(x, 0f, x, height.toFloat(), linePaint)
                    x += step
                }
                var y = 24f
                while (y < height) {
                    canvas.drawLine(0f, y, width.toFloat(), y, linePaint)
                    y += step
                }
            }
            PdfPaperTemplate.STRUCTURED -> {
                val bandPaint = Paint().apply {
                    color = Color.rgb(252, 246, 243)
                }
                canvas.drawRect(0f, 0f, width.toFloat(), 110f, bandPaint)
                val accentLine = Paint().apply {
                    color = Color.rgb(214, 208, 196)
                    strokeWidth = 1f
                }
                canvas.drawLine(0f, 110f, width.toFloat(), 110f, accentLine)
            }
        }
    }

    private fun drawPageAnnotations(
        canvas: Canvas,
        pageWidth: Float,
        pageHeight: Float,
        edits: PdfPageEditData
    ) {
        for (stroke in edits.strokes) {
            if (stroke.points.isEmpty()) continue
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = stroke.colorArgb
                alpha = if (stroke.isHighlighter) 95 else 255
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = max(1.5f, stroke.strokeWidthRatio * pageWidth)
            }
            if (stroke.points.size == 1) {
                val (nx, ny) = stroke.points.first()
                canvas.drawPoint(nx * pageWidth, ny * pageHeight, paint)
            } else {
                val path = Path()
                val first = stroke.points.first()
                path.moveTo(first.first * pageWidth, first.second * pageHeight)
                for (i in 1 until stroke.points.size) {
                    val prev = stroke.points[i - 1]
                    val curr = stroke.points[i]
                    val midX = ((prev.first + curr.first) / 2f) * pageWidth
                    val midY = ((prev.second + curr.second) / 2f) * pageHeight
                    path.quadTo(prev.first * pageWidth, prev.second * pageHeight, midX, midY)
                }
                val last = stroke.points.last()
                path.lineTo(last.first * pageWidth, last.second * pageHeight)
                canvas.drawPath(path, paint)
            }
        }

        for (note in edits.textNotes) {
            val content = note.text.trim()
            if (content.isEmpty()) continue
            val x = (note.xRatio * pageWidth).coerceIn(12f, max(12f, pageWidth - 60f))
            val y = (note.yRatio * pageHeight).coerceIn(12f, max(12f, pageHeight - 24f))
            val maxWrapWidth = (pageWidth - x - 16f).roundToInt().coerceAtLeast(80)
            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = note.colorArgb
                textSize = max(9f, note.fontSizeRatio * pageWidth)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val layout = StaticLayout.Builder
                .obtain(content, 0, content.length, textPaint, maxWrapWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2f, 1.15f)
                .build()
            canvas.save()
            canvas.translate(x, y)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    companion object {
        fun buildUniqueFileName(rawTitle: String, dir: File): String {
            val sanitized = rawTitle
                .substringBeforeLast('.')
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .trim('_')
                .ifBlank { "Document" }
                .take(48)
            var candidate = "$sanitized.pdf"
            var counter = 1
            while (File(dir, candidate).exists()) {
                candidate = "${sanitized}_$counter.pdf"
                counter++
            }
            return candidate
        }
    }
}
