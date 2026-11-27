package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pdf.PdfPageEditData
import com.example.pdf.PdfPageSize
import com.example.pdf.PdfPaperTemplate
import com.example.pdf.PdfStrokeAnnotation
import com.example.pdf.PdfTextAnnotation
import com.example.ui.state.EditToolMode
import com.example.ui.state.PdfEditUiState
import kotlin.math.max
import kotlin.math.roundToInt

private val PEN_COLORS = listOf(
    Color(0xFF1C1917), // Ink Black
    Color(0xFFB71C1C), // Crimson
    Color(0xFF1D4ED8), // Cobalt Blue
    Color(0xFF15803D)  // Forest Green
)

private val HIGHLIGHT_COLORS = listOf(
    Color(0xFFFACC15), // Sunny Yellow
    Color(0xFF4ADE80), // Mint Green
    Color(0xFFFB7185)  // Rose Pink
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfEditOverlay(
    documentName: String,
    originalPageCount: Int,
    pageSizes: List<PdfPageSize>,
    editState: PdfEditUiState,
    onSelectPage: (Int) -> Unit,
    onAddBlankPage: (PdfPaperTemplate) -> Unit,
    onAddStroke: (Int, PdfStrokeAnnotation) -> Unit,
    onAddTextNote: (Int, PdfTextAnnotation) -> Unit,
    onUpdateTextNotePosition: (Int, String, Float, Float) -> Unit,
    onUpdateTextNoteContent: (Int, String, String, Int, Float) -> Unit,
    onDeleteTextNote: (Int, String) -> Unit,
    onUndo: (Int) -> Unit,
    onClearPage: (Int) -> Unit,
    onRenameDocument: (String) -> Unit,
    onSave: (saveAsCopy: Boolean) -> Unit,
    onCancel: () -> Unit
) {
    var toolMode by remember { mutableStateOf(EditToolMode.PEN) }
    var penColor by remember { mutableStateOf(PEN_COLORS.first()) }
    var highlightColor by remember { mutableStateOf(HIGHLIGHT_COLORS.first()) }
    var penStrokeRatio by remember { mutableFloatStateOf(0.0055f) }

    var showAddPageMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var pendingTextAnchor by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var editingTextNote by remember { mutableStateOf<PdfTextAnnotation?>(null) }

    val totalPages = editState.totalPageCount(originalPageCount)
    val pageIdx = editState.editingPageIndex.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
    val pageEdits = editState.editsByPage[pageIdx] ?: PdfPageEditData()
    val addedTemplateForCurrentPage = if (pageIdx >= originalPageCount) {
        editState.addedPagesTemplates.getOrNull(pageIdx - originalPageCount) ?: PdfPaperTemplate.BLANK
    } else {
        null
    }

    val currentPageAspect = remember(pageIdx, pageSizes) {
        val sz = pageSizes.getOrNull(pageIdx) ?: pageSizes.lastOrNull()
        if (sz != null && sz.height > 0) {
            (sz.width.toFloat() / sz.height.toFloat()).coerceIn(0.55f, 1.6f)
        } else {
            595f / 842f
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onCancel,
                        enabled = !editState.isSaving,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("cancel_edit_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Cancel editing"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = documentName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Editing Page ${pageIdx + 1} of $totalPages",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showRenameDialog = true },
                        enabled = !editState.isSaving,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("rename_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DriveFileRenameOutline,
                            contentDescription = "Rename PDF"
                        )
                    }

                    Button(
                        onClick = { onSave(false) },
                        enabled = !editState.isSaving,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("save_edited_pdf_button")
                    ) {
                        if (editState.isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save PDF", style = MaterialTheme.typography.labelLarge)
                    }
                }
            )
        },
        bottomBar = {
            EditToolsDock(
                toolMode = toolMode,
                penColor = penColor,
                highlightColor = highlightColor,
                penStrokeRatio = penStrokeRatio,
                canUndo = editState.undoHistoryByPage[pageIdx].orEmpty().isNotEmpty(),
                hasPageMarks = pageEdits.strokes.isNotEmpty() || pageEdits.textNotes.isNotEmpty(),
                onSelectTool = { toolMode = it },
                onSelectPenColor = { penColor = it },
                onSelectHighlightColor = { highlightColor = it },
                onSelectStrokeWidth = { penStrokeRatio = it },
                onQuickAddText = {
                    pendingTextAnchor = 0.14f to 0.22f
                },
                onUndo = { onUndo(pageIdx) },
                onClearPage = { onClearPage(pageIdx) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Page switcher + Add Page bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onSelectPage(pageIdx - 1) },
                            enabled = pageIdx > 0 && !editState.isSaving,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.NavigateBefore,
                                contentDescription = "Previous page"
                            )
                        }
                        Text(
                            text = "Page ${pageIdx + 1}/$totalPages",
                            style = MaterialTheme.typography.labelLarge
                        )
                        IconButton(
                            onClick = { onSelectPage(pageIdx + 1) },
                            enabled = pageIdx < totalPages - 1 && !editState.isSaving,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.NavigateNext,
                                contentDescription = "Next page"
                            )
                        }
                    }

                    Box {
                        OutlinedButton(
                            onClick = { showAddPageMenu = true },
                            enabled = !editState.isSaving,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("add_page_in_editor_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NoteAdd,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("+ Page", style = MaterialTheme.typography.labelMedium)
                        }
                        DropdownMenu(
                            expanded = showAddPageMenu,
                            onDismissRequest = { showAddPageMenu = false }
                        ) {
                            listOf(
                                PdfPaperTemplate.BLANK,
                                PdfPaperTemplate.LINED,
                                PdfPaperTemplate.GRID
                            ).forEach { template ->
                                DropdownMenuItem(
                                    text = { Text("Add ${template.label} Page") },
                                    leadingIcon = {
                                        Icon(imageVector = Icons.Filled.Add, contentDescription = null)
                                    },
                                    onClick = {
                                        showAddPageMenu = false
                                        onAddBlankPage(template)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (editState.editErrorMessage != null) {
                Text(
                    text = editState.editErrorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            // Hint banner for current tool
            Text(
                text = when (toolMode) {
                    EditToolMode.PEN -> "Draw or sign anywhere on the page"
                    EditToolMode.HIGHLIGHTER -> "Drag across text to highlight"
                    EditToolMode.TEXT -> "Tap anywhere on the page to write text (drag notes to move)"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 6.dp)
            )

            // Interactive PDF Page Canvas
            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                EditablePageCanvas(
                    pageIdx = pageIdx,
                    aspectRatio = currentPageAspect,
                    pageBitmap = editState.currentPageBitmap,
                    isLoadingBitmap = editState.isLoadingPageBitmap,
                    addedTemplate = addedTemplateForCurrentPage,
                    pageEdits = pageEdits,
                    toolMode = toolMode,
                    activeColor = if (toolMode == EditToolMode.HIGHLIGHTER) highlightColor else penColor,
                    activeStrokeRatio = if (toolMode == EditToolMode.HIGHLIGHTER) 0.032f else penStrokeRatio,
                    onCommitStroke = { stroke -> onAddStroke(pageIdx, stroke) },
                    onTapToWrite = { xRatio, yRatio ->
                        pendingTextAnchor = xRatio to yRatio
                    },
                    onDragTextNote = { noteId, nx, ny ->
                        onUpdateTextNotePosition(pageIdx, noteId, nx, ny)
                    },
                    onTapTextNote = { note ->
                        editingTextNote = note
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(currentPageAspect, matchHeightConstraintsFirst = maxWidth / maxHeight > currentPageAspect)
                )
            }
        }
    }

    // Rename PDF Dialog
    if (showRenameDialog) {
        var nameInput by remember(documentName) {
            mutableStateOf(documentName.removeSuffix(".pdf"))
        }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename PDF") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Document Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameDocument(nameInput)
                        showRenameDialog = false
                    }
                ) {
                    Text("Save Name")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // New Text Note Dialog
    val anchor = pendingTextAnchor
    if (anchor != null) {
        WriteTextNoteDialog(
            title = "Write on PDF",
            initialText = "",
            initialColor = penColor,
            initialSizeRatio = 0.024f,
            showDelete = false,
            onDismiss = { pendingTextAnchor = null },
            onDelete = {},
            onConfirm = { text, colorArgb, sizeRatio ->
                onAddTextNote(
                    pageIdx,
                    PdfTextAnnotation(
                        id = "note_${System.currentTimeMillis()}",
                        xRatio = anchor.first,
                        yRatio = anchor.second,
                        text = text,
                        colorArgb = colorArgb,
                        fontSizeRatio = sizeRatio
                    )
                )
                pendingTextAnchor = null
            }
        )
    }

    // Edit Existing Text Note Dialog
    val noteToEdit = editingTextNote
    if (noteToEdit != null) {
        WriteTextNoteDialog(
            title = "Edit Text Note",
            initialText = noteToEdit.text,
            initialColor = Color(noteToEdit.colorArgb),
            initialSizeRatio = noteToEdit.fontSizeRatio,
            showDelete = true,
            onDismiss = { editingTextNote = null },
            onDelete = {
                onDeleteTextNote(pageIdx, noteToEdit.id)
                editingTextNote = null
            },
            onConfirm = { text, colorArgb, sizeRatio ->
                onUpdateTextNoteContent(pageIdx, noteToEdit.id, text, colorArgb, sizeRatio)
                editingTextNote = null
            }
        )
    }
}

@Composable
private fun EditablePageCanvas(
    pageIdx: Int,
    aspectRatio: Float,
    pageBitmap: android.graphics.Bitmap?,
    isLoadingBitmap: Boolean,
    addedTemplate: PdfPaperTemplate?,
    pageEdits: PdfPageEditData,
    toolMode: EditToolMode,
    activeColor: Color,
    activeStrokeRatio: Float,
    onCommitStroke: (PdfStrokeAnnotation) -> Unit,
    onTapToWrite: (Float, Float) -> Unit,
    onDragTextNote: (String, Float, Float) -> Unit,
    onTapTextNote: (PdfTextAnnotation) -> Unit,
    modifier: Modifier = Modifier
) {
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    val activePoints = remember(pageIdx) { mutableStateListOf<Pair<Float, Float>>() }
    val density = LocalDensity.current

    Box(
        modifier = modifier
            .shadow(4.dp, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .onSizeChanged { canvasSize = it }
            .pointerInput(pageIdx, toolMode, activeColor, activeStrokeRatio) {
                if (toolMode == EditToolMode.TEXT) {
                    detectTapGestures { offset ->
                        val w = max(1, canvasSize.width).toFloat()
                        val h = max(1, canvasSize.height).toFloat()
                        val rx = (offset.x / w).coerceIn(0.04f, 0.78f)
                        val ry = (offset.y / h).coerceIn(0.04f, 0.88f)
                        onTapToWrite(rx, ry)
                    }
                } else {
                    detectDragGestures(
                        onDragStart = { offset ->
                            activePoints.clear()
                            val w = max(1, canvasSize.width).toFloat()
                            val h = max(1, canvasSize.height).toFloat()
                            activePoints.add(
                                (offset.x / w).coerceIn(0f, 1f) to (offset.y / h).coerceIn(0f, 1f)
                            )
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val w = max(1, canvasSize.width).toFloat()
                            val h = max(1, canvasSize.height).toFloat()
                            activePoints.add(
                                (change.position.x / w).coerceIn(0f, 1f) to
                                    (change.position.y / h).coerceIn(0f, 1f)
                            )
                        },
                        onDragEnd = {
                            if (activePoints.isNotEmpty()) {
                                onCommitStroke(
                                    PdfStrokeAnnotation(
                                        points = activePoints.toList(),
                                        colorArgb = activeColor.toArgb(),
                                        strokeWidthRatio = activeStrokeRatio,
                                        isHighlighter = toolMode == EditToolMode.HIGHLIGHTER
                                    )
                                )
                            }
                            activePoints.clear()
                        },
                        onDragCancel = {
                            activePoints.clear()
                        }
                    )
                }
            }
            .testTag("pdf_edit_canvas")
    ) {
        if (addedTemplate != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(Color.White)
                val gridColor = Color(0xFFE2E6EC)
                when (addedTemplate) {
                    PdfPaperTemplate.BLANK -> Unit
                    PdfPaperTemplate.LINED -> {
                        val step = size.height / 28f
                        var y = step * 3f
                        while (y < size.height - step) {
                            drawLine(
                                color = gridColor,
                                start = Offset(size.width * 0.07f, y),
                                end = Offset(size.width * 0.93f, y),
                                strokeWidth = 1.dp.toPx()
                            )
                            y += step
                        }
                    }
                    PdfPaperTemplate.GRID -> {
                        val step = size.width / 24f
                        var x = step
                        while (x < size.width) {
                            drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 0.8.dp.toPx())
                            x += step
                        }
                        var y = step
                        while (y < size.height) {
                            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 0.8.dp.toPx())
                            y += step
                        }
                    }
                    PdfPaperTemplate.STRUCTURED -> Unit
                }
            }
        } else if (pageBitmap != null && !pageBitmap.isRecycled) {
            Image(
                bitmap = pageBitmap.asImageBitmap(),
                contentDescription = "PDF page ${pageIdx + 1}",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
        } else if (isLoadingBitmap) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Render committed strokes and active stroke
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            fun renderStroke(
                points: List<Pair<Float, Float>>,
                color: Color,
                widthRatio: Float,
                isHighlighter: Boolean
            ) {
                if (points.isEmpty()) return
                val strokeColor = if (isHighlighter) color.copy(alpha = 0.38f) else color
                val strokePx = max(2f, widthRatio * w)
                if (points.size == 1) {
                    drawCircle(
                        color = strokeColor,
                        radius = strokePx / 2f,
                        center = Offset(points.first().first * w, points.first().second * h)
                    )
                } else {
                    val path = Path().apply {
                        val first = points.first()
                        moveTo(first.first * w, first.second * h)
                        for (i in 1 until points.size) {
                            val prev = points[i - 1]
                            val curr = points[i]
                            val midX = ((prev.first + curr.first) / 2f) * w
                            val midY = ((prev.second + curr.second) / 2f) * h
                            quadraticTo(prev.first * w, prev.second * h, midX, midY)
                        }
                        val last = points.last()
                        lineTo(last.first * w, last.second * h)
                    }
                    drawPath(
                        path = path,
                        color = strokeColor,
                        style = Stroke(
                            width = strokePx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }

            pageEdits.strokes.forEach { stroke ->
                renderStroke(
                    points = stroke.points,
                    color = Color(stroke.colorArgb),
                    widthRatio = stroke.strokeWidthRatio,
                    isHighlighter = stroke.isHighlighter
                )
            }
            if (activePoints.isNotEmpty()) {
                renderStroke(
                    points = activePoints,
                    color = activeColor,
                    widthRatio = activeStrokeRatio,
                    isHighlighter = toolMode == EditToolMode.HIGHLIGHTER
                )
            }
        }

        // Render draggable / editable typed text annotations
        pageEdits.textNotes.forEach { note ->
            val w = max(1, canvasSize.width).toFloat()
            val h = max(1, canvasSize.height).toFloat()
            val xPx = (note.xRatio * w).roundToInt()
            val yPx = (note.yRatio * h).roundToInt()
            val fontSizeSp = with(density) { (note.fontSizeRatio * w).coerceAtLeast(18f).toSp() }

            Box(
                modifier = Modifier
                    .offset { IntOffset(xPx, yPx) }
                    .border(
                        width = 1.dp,
                        color = Color(note.colorArgb).copy(alpha = 0.35f),
                        shape = RoundedCornerShape(6.dp)
                    )
                    .background(Color.White.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .pointerInput(note.id, canvasSize) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val curW = max(1, canvasSize.width).toFloat()
                            val curH = max(1, canvasSize.height).toFloat()
                            val newX = note.xRatio + (dragAmount.x / curW)
                            val newY = note.yRatio + (dragAmount.y / curH)
                            onDragTextNote(note.id, newX, newY)
                        }
                    }
                    .clickable { onTapTextNote(note) }
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = note.text,
                    color = Color(note.colorArgb),
                    fontSize = fontSizeSp,
                    lineHeight = fontSizeSp * 1.2f
                )
            }
        }
    }
}

@Composable
private fun EditToolsDock(
    toolMode: EditToolMode,
    penColor: Color,
    highlightColor: Color,
    penStrokeRatio: Float,
    canUndo: Boolean,
    hasPageMarks: Boolean,
    onSelectTool: (EditToolMode) -> Unit,
    onSelectPenColor: (Color) -> Unit,
    onSelectHighlightColor: (Color) -> Unit,
    onSelectStrokeWidth: (Float) -> Unit,
    onQuickAddText: () -> Unit,
    onUndo: () -> Unit,
    onClearPage: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 4.dp,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    FilterChip(
                        selected = toolMode == EditToolMode.PEN,
                        onClick = { onSelectTool(EditToolMode.PEN) },
                        label = { Text(EditToolMode.PEN.label) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Draw,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("tool_pen_chip")
                    )
                    FilterChip(
                        selected = toolMode == EditToolMode.HIGHLIGHTER,
                        onClick = { onSelectTool(EditToolMode.HIGHLIGHTER) },
                        label = { Text(EditToolMode.HIGHLIGHTER.label) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.BorderColor,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer
                        ),
                        modifier = Modifier.testTag("tool_highlight_chip")
                    )
                    FilterChip(
                        selected = toolMode == EditToolMode.TEXT,
                        onClick = { onSelectTool(EditToolMode.TEXT) },
                        label = { Text(EditToolMode.TEXT.label) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.TextFields,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("tool_text_chip")
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onUndo,
                        enabled = canUndo,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("edit_undo_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Undo"
                        )
                    }
                    IconButton(
                        onClick = onClearPage,
                        enabled = hasPageMarks,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("edit_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = "Clear page edits"
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                // Color Swatches
                val colors = if (toolMode == EditToolMode.HIGHLIGHTER) HIGHLIGHT_COLORS else PEN_COLORS
                val selectedColor = if (toolMode == EditToolMode.HIGHLIGHTER) highlightColor else penColor

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    colors.forEach { swatch ->
                        val isSelected = swatch == selectedColor
                        Box(
                            modifier = Modifier
                                .size(if (isSelected) 30.dp else 26.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onBackground
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                    shape = CircleShape
                                )
                                .clickable {
                                    if (toolMode == EditToolMode.HIGHLIGHTER) {
                                        onSelectHighlightColor(swatch)
                                    } else {
                                        onSelectPenColor(swatch)
                                    }
                                }
                        )
                    }
                }

                // Stroke weight or quick add text button
                if (toolMode == EditToolMode.PEN) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "Fine" to 0.0032f,
                            "Med" to 0.0055f,
                            "Bold" to 0.0095f
                        ).forEach { (label, ratio) ->
                            val selected = penStrokeRatio == ratio
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onSelectStrokeWidth(ratio) }
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                } else if (toolMode == EditToolMode.TEXT) {
                    OutlinedButton(
                        onClick = onQuickAddText,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("add_text_note_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Text Box", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun WriteTextNoteDialog(
    title: String,
    initialText: String,
    initialColor: Color,
    initialSizeRatio: Float,
    showDelete: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onConfirm: (text: String, colorArgb: Int, fontSizeRatio: Float) -> Unit
) {
    var text by remember(initialText) { mutableStateOf(initialText) }
    var selectedColor by remember(initialColor) { mutableStateOf(initialColor) }
    var sizeRatio by remember(initialSizeRatio) { mutableFloatStateOf(initialSizeRatio) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Text to write on PDF") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("write_text_dialog_input")
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Color:", style = MaterialTheme.typography.labelMedium)
                    PEN_COLORS.forEach { swatch ->
                        val active = swatch == selectedColor
                        Box(
                            modifier = Modifier
                                .size(if (active) 26.dp else 22.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(
                                    width = if (active) 2.dp else 1.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = swatch }
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Size:", style = MaterialTheme.typography.labelMedium)
                    listOf(
                        "Small" to 0.018f,
                        "Medium" to 0.024f,
                        "Large" to 0.034f
                    ).forEach { (label, ratio) ->
                        FilterChip(
                            selected = sizeRatio == ratio,
                            onClick = { sizeRatio = ratio },
                            label = { Text(label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text, selectedColor.toArgb(), sizeRatio) },
                enabled = text.trim().isNotEmpty(),
                modifier = Modifier.testTag("confirm_write_text_button")
            ) {
                Text("Place Text")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (showDelete) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}
