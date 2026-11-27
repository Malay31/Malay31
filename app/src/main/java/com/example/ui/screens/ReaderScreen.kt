package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.PdfBookmarkEntity
import com.example.data.PdfSummary
import com.example.data.ThemeMode
import com.example.ui.components.ThemeToggleButton
import com.example.ui.state.DocumentLoadState
import com.example.ui.state.ReaderViewModel
import com.example.ui.theme.LocalFolioDarkTheme
import com.rajat.pdfviewer.PdfRendererView
import com.rajat.pdfviewer.compose.PdfRendererViewCompose
import com.rajat.pdfviewer.util.CacheStrategy
import com.rajat.pdfviewer.util.PdfSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    uriString: String,
    viewModel: ReaderViewModel,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onSelectThemeMode: (ThemeMode) -> Unit = {},
    onNavigateBack: () -> Unit
) {
    LaunchedEffect(uriString) {
        viewModel.openDocument(uriString)
    }

    val documentState by viewModel.documentState.collectAsStateWithLifecycle()
    val currentPageIndex by viewModel.currentPageIndex.collectAsStateWithLifecycle()
    val isFavorite by viewModel.isFavorite.collectAsStateWithLifecycle()
    val pdfReloadVersion by viewModel.pdfReloadVersion.collectAsStateWithLifecycle()
    val editState by viewModel.editState.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val summaryState by viewModel.summaryState.collectAsStateWithLifecycle()
    val summaryStyle by viewModel.summaryStyle.collectAsStateWithLifecycle()
    val summarizeFullDoc by viewModel.summarizeFullDoc.collectAsStateWithLifecycle()
    val chatState by viewModel.chatState.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val sheetSnackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var showAiSheet by rememberSaveable { mutableStateOf(false) }
    var aiSheetInitialTab by rememberSaveable { mutableStateOf(AiPanelTab.SUMMARY) }
    var showSupportingPane by rememberSaveable { mutableStateOf(true) }
    var showBookmarksSheet by rememberSaveable { mutableStateOf(false) }
    var showThumbnailsSheet by rememberSaveable { mutableStateOf(false) }
    var showThumbnailsSidebar by rememberSaveable { mutableStateOf(true) }
    var zoomScale by rememberSaveable { mutableFloatStateOf(1f) }
    var isZoomedIn by rememberSaveable { mutableStateOf(false) }
    var pdfRendererView by remember { mutableStateOf<PdfRendererView?>(null) }

    val isCurrentPageBookmarked = remember(bookmarks, currentPageIndex) {
        bookmarks.any { it.pageIndex == currentPageIndex }
    }
    val bookmarkedPages = remember(bookmarks) {
        bookmarks.map { it.pageIndex }.toSet()
    }

    val readyDoc = documentState as? DocumentLoadState.Ready
    var pendingExportSummary by remember { mutableStateOf<PdfSummary?>(null) }
    var jumpTargetPage by rememberSaveable(uriString) { mutableStateOf<Int?>(null) }

    val showFeedback: (String) -> Unit = { message ->
        coroutineScope.launch {
            if (showAiSheet) {
                sheetSnackbarHostState.showSnackbar(message)
            } else {
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    val exportSummaryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { destinationUri ->
        val summaryToExport = pendingExportSummary
        pendingExportSummary = null
        if (destinationUri != null && summaryToExport != null) {
            val exportText = summaryToExport.toExportText(readyDoc?.displayName)
            coroutineScope.launch {
                val succeeded = withContext(Dispatchers.IO) {
                    runCatching {
                        val outStream = context.contentResolver.openOutputStream(destinationUri, "wt")
                            ?: context.contentResolver.openOutputStream(destinationUri)
                            ?: error("Unable to open destination file.")
                        outStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                            writer.write(exportText)
                        }
                    }.isSuccess
                }
                showFeedback(
                    context.getString(
                        if (succeeded) {
                            R.string.summary_exported_notice
                        } else {
                            R.string.summary_export_failed_notice
                        }
                    )
                )
            }
        }
    }

    val launchExportSummary: (PdfSummary) -> Unit = { summary ->
        pendingExportSummary = summary
        exportSummaryLauncher.launch(summary.buildExportFileName(readyDoc?.displayName))
    }

    val launchShareSummary: (PdfSummary) -> Unit = { summary ->
        val shareText = summary.toExportText(readyDoc?.displayName)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${summary.title} — Summary")
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        val chooserIntent = Intent.createChooser(
            sendIntent,
            context.getString(R.string.action_share_summary)
        )
        try {
            context.startActivity(chooserIntent)
        } catch (_: ActivityNotFoundException) {
            showFeedback(context.getString(R.string.summary_share_unavailable_notice))
        }
    }

    LaunchedEffect(readyDoc?.uriString) {
        if (readyDoc != null && readyDoc.initialPage > 0) {
            jumpTargetPage = readyDoc.initialPage
        }
    }

    BackHandler(enabled = editState.isEditMode) {
        viewModel.exitEditMode()
    }

    if (editState.isEditMode && readyDoc != null) {
        PdfEditOverlay(
            documentName = readyDoc.displayName,
            originalPageCount = readyDoc.pageCount,
            pageSizes = readyDoc.pageSizes,
            editState = editState,
            onSelectPage = viewModel::selectEditPage,
            onAddBlankPage = viewModel::addBlankPageInEditor,
            onAddStroke = viewModel::addStrokeToEditPage,
            onAddTextNote = viewModel::addTextNoteToEditPage,
            onUpdateTextNotePosition = viewModel::updateTextNotePosition,
            onUpdateTextNoteContent = viewModel::updateTextNoteContent,
            onDeleteTextNote = viewModel::deleteTextNote,
            onUndo = viewModel::undoLastEditOnPage,
            onClearPage = viewModel::clearEditsOnPage,
            onRenameDocument = viewModel::renameActiveDocument,
            onSave = { saveAsCopy ->
                viewModel.saveEditedPdf(saveAsCopy = saveAsCopy) { notice, targetPage, _ ->
                    jumpTargetPage = targetPage
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(notice)
                    }
                }
            },
            onCancel = viewModel::exitEditMode
        )
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpandedLayout = maxWidth >= 840.dp
        val isDarkTheme = LocalFolioDarkTheme.current
        val readerDeskBackground = if (isDarkTheme) {
            MaterialTheme.colorScheme.surfaceContainerLowest
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
        val readerDeskArgb = readerDeskBackground.toArgb()

        LaunchedEffect(pdfRendererView, readerDeskArgb) {
            pdfRendererView?.setBackgroundColor(readerDeskArgb)
        }

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = readerDeskBackground,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("back_to_library_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                    },
                    title = {
                        Column(
                            modifier = if (readyDoc != null) {
                                Modifier.clickable {
                                    if (isExpandedLayout) {
                                        showThumbnailsSidebar = !showThumbnailsSidebar
                                    } else {
                                        showThumbnailsSheet = true
                                    }
                                }
                            } else {
                                Modifier
                            }
                        ) {
                            Text(
                                text = readyDoc?.displayName ?: "Opening PDF…",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (readyDoc != null) {
                                Text(
                                    text = "Page ${currentPageIndex + 1} of ${readyDoc.pageCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        if (readyDoc != null) {
                            if (isZoomedIn || zoomScale > 1.05f) {
                                IconButton(
                                    onClick = { pdfRendererView?.resetZoom() },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("reset_zoom_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ZoomOutMap,
                                        contentDescription = stringResource(R.string.action_reset_zoom)
                                    )
                                }
                            }

                            if (isExpandedLayout) {
                                IconButton(
                                    onClick = { showThumbnailsSidebar = !showThumbnailsSidebar },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("top_thumbnails_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.GridView,
                                        contentDescription = stringResource(R.string.action_page_thumbnails),
                                        tint = if (showThumbnailsSidebar) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }

                            IconButton(
                                onClick = { viewModel.toggleFavorite() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("reader_favorite_button")
                            ) {
                                Icon(
                                    imageVector = if (isFavorite) {
                                        Icons.Filled.Favorite
                                    } else {
                                        Icons.Outlined.FavoriteBorder
                                    },
                                    contentDescription = stringResource(R.string.action_favorite),
                                    tint = if (isFavorite) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }

                            IconButton(
                                onClick = { viewModel.enterEditMode() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("edit_pdf_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = stringResource(R.string.action_edit_pdf),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            IconButton(
                                onClick = { viewModel.toggleBookmarkOnCurrentPage() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("bookmark_button")
                            ) {
                                Icon(
                                    imageVector = if (isCurrentPageBookmarked) {
                                        Icons.Filled.Bookmark
                                    } else {
                                        Icons.Outlined.BookmarkBorder
                                    },
                                    contentDescription = stringResource(R.string.action_bookmark),
                                    tint = if (isCurrentPageBookmarked) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }

                            if (bookmarks.isNotEmpty()) {
                                IconButton(
                                    onClick = { showBookmarksSheet = true },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("bookmarks_list_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Bookmarks,
                                        contentDescription = "View bookmarks"
                                    )
                                }
                            }

                            FilledTonalButton(
                                onClick = {
                                    if (isExpandedLayout) {
                                        showSupportingPane = !showSupportingPane
                                    } else {
                                        aiSheetInitialTab = AiPanelTab.SUMMARY
                                        showAiSheet = true
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("ai_assistant_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isExpandedLayout && showSupportingPane) "Hide AI" else "AI",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        ThemeToggleButton(
                            themeMode = themeMode,
                            isCurrentlyDark = isDarkTheme,
                            onSelectThemeMode = onSelectThemeMode
                        )
                    }
                )
            }
        ) { innerPadding ->
            when (val state = documentState) {
                DocumentLoadState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "Preparing your PDF…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                is DocumentLoadState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "Could not open PDF",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = onNavigateBack) {
                                Text("Back to Library")
                            }
                        }
                    }
                }

                is DocumentLoadState.Ready -> {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        // Left Page Thumbnails Sidebar on Expanded Screens
                        if (isExpandedLayout && showThumbnailsSidebar) {
                            PageThumbnailsSidebar(
                                uriString = state.uriString,
                                reloadVersion = pdfReloadVersion,
                                pageCount = state.pageCount,
                                pageSizes = state.pageSizes,
                                currentPageIndex = currentPageIndex,
                                bookmarkedPages = bookmarkedPages,
                                loadThumbnail = { pageIdx ->
                                    viewModel.loadPageThumbnail(state.uriString, pageIdx)
                                },
                                onSelectPage = { targetPage ->
                                    jumpTargetPage = targetPage
                                    pdfRendererView?.jumpToPage(targetPage)
                                    viewModel.onPageVisible(targetPage)
                                },
                                onClose = { showThumbnailsSidebar = false }
                            )
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }

                        // Primary Reading Canvas powered by PdfRendererViewCompose
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(readerDeskBackground)
                                .testTag("reader_canvas_box")
                        ) {
                            var isRenderingPdf by remember(state.uriString) { mutableStateOf(true) }

                            val parsedUri = remember(state.uriString, pdfReloadVersion) { Uri.parse(state.uriString) }
                            val pdfSource = remember(parsedUri, pdfReloadVersion) {
                                if (parsedUri.scheme == "file" && parsedUri.path != null) {
                                    PdfSource.LocalFile(java.io.File(parsedUri.path!!))
                                } else {
                                    PdfSource.LocalUri(parsedUri)
                                }
                            }

                            key(state.uriString, pdfReloadVersion) {
                                PdfRendererViewCompose(
                                    source = pdfSource,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(bottom = 76.dp)
                                        .testTag("pdf_renderer_view"),
                                    cacheStrategy = CacheStrategy.MAXIMIZE_PERFORMANCE,
                                    maxZoomScale = 3.5f,
                                    lifecycleOwner = lifecycleOwner,
                                    jumpToPage = jumpTargetPage,
                                    statusCallBack = object : PdfRendererView.StatusCallBack {
                                        override fun onPdfLoadStart() {
                                            isRenderingPdf = true
                                        }

                                        override fun onPdfLoadProgress(
                                            progress: Int,
                                            downloadedBytes: Long,
                                            totalBytes: Long?
                                        ) {}

                                        override fun onPdfLoadSuccess(absolutePath: String) {
                                            isRenderingPdf = false
                                        }

                                        override fun onError(error: Throwable) {
                                            isRenderingPdf = false
                                            viewModel.onRenderError(
                                                error.localizedMessage ?: "Failed to render PDF."
                                            )
                                        }

                                        override fun onPageChanged(currentPage: Int, totalPage: Int) {
                                            isRenderingPdf = false
                                            viewModel.onPageVisible(currentPage)
                                        }

                                        override fun onPdfRenderStart() {}

                                        override fun onPdfRenderSuccess() {
                                            isRenderingPdf = false
                                        }
                                    },
                                    zoomListener = object : PdfRendererView.ZoomListener {
                                        override fun onZoomChanged(zoomedIn: Boolean, scale: Float) {
                                            isZoomedIn = zoomedIn
                                            zoomScale = scale
                                        }
                                    },
                                    onReady = { view ->
                                        pdfRendererView = view
                                        view.setBackgroundColor(readerDeskArgb)
                                    }
                                )
                            }

                            if (isRenderingPdf) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }

                            // Bottom Scrubber & Quick Actions Bar
                            ReaderBottomOverlay(
                                currentPageIndex = currentPageIndex,
                                pageCount = state.pageCount,
                                zoomScale = zoomScale,
                                onZoomIn = { pdfRendererView?.zoomIn() },
                                onZoomOut = { pdfRendererView?.zoomOut() },
                                onJumpToPage = { targetPage ->
                                    jumpTargetPage = targetPage
                                    pdfRendererView?.jumpToPage(targetPage)
                                    viewModel.onPageVisible(targetPage)
                                },
                                onOpenThumbnails = {
                                    if (isExpandedLayout) {
                                        showThumbnailsSidebar = !showThumbnailsSidebar
                                    } else {
                                        showThumbnailsSheet = true
                                    }
                                },
                                onQuickAskClick = {
                                    if (isExpandedLayout) {
                                        showSupportingPane = true
                                    } else {
                                        aiSheetInitialTab = AiPanelTab.CHAT
                                        showAiSheet = true
                                    }
                                },
                                showQuickAiPill = !isExpandedLayout,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            )
                        }

                        // Canonical Expanded Supporting Pane on Tablets / Foldables
                        if (isExpandedLayout && showSupportingPane) {
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            AiCompanionPanel(
                                documentName = state.displayName,
                                currentPageIndex = currentPageIndex,
                                summaryState = summaryState,
                                summaryStyle = summaryStyle,
                                summarizeFullDoc = summarizeFullDoc,
                                chatState = chatState,
                                initialTab = aiSheetInitialTab,
                                onSelectSummaryStyle = viewModel::setSummaryStyle,
                                onSelectFullDoc = viewModel::setSummarizeFullDoc,
                                onGenerateSummary = viewModel::generateSummary,
                                onSendChatMessage = viewModel::sendChatMessage,
                                onResetChat = viewModel::resetChat,
                                onDismissChatError = viewModel::dismissChatError,
                                onCopiedNotice = {
                                    showFeedback("Summary copied to clipboard")
                                },
                                onExportSummary = launchExportSummary,
                                onShareSummary = launchShareSummary,
                                modifier = Modifier
                                    .width(390.dp)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
            }
        }

        // Compact / Medium AI Companion Modal Sheet
        if (!isExpandedLayout && showAiSheet && readyDoc != null) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showAiSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.background
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(620.dp)
                ) {
                    AiCompanionPanel(
                        documentName = readyDoc.displayName,
                        currentPageIndex = currentPageIndex,
                        summaryState = summaryState,
                        summaryStyle = summaryStyle,
                        summarizeFullDoc = summarizeFullDoc,
                        chatState = chatState,
                        initialTab = aiSheetInitialTab,
                        onSelectSummaryStyle = viewModel::setSummaryStyle,
                        onSelectFullDoc = viewModel::setSummarizeFullDoc,
                        onGenerateSummary = viewModel::generateSummary,
                        onSendChatMessage = viewModel::sendChatMessage,
                        onResetChat = viewModel::resetChat,
                        onDismissChatError = viewModel::dismissChatError,
                        onCopiedNotice = {
                            showFeedback("Summary copied to clipboard")
                        },
                        onExportSummary = launchExportSummary,
                        onShareSummary = launchShareSummary,
                        modifier = Modifier.fillMaxSize()
                    )
                    SnackbarHost(
                        hostState = sheetSnackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Bookmarks Modal Sheet
        if (showBookmarksSheet) {
            BookmarksBottomSheet(
                bookmarks = bookmarks,
                onSelectBookmark = { page ->
                    showBookmarksSheet = false
                    jumpTargetPage = page
                    pdfRendererView?.jumpToPage(page)
                    viewModel.onPageVisible(page)
                },
                onDismiss = { showBookmarksSheet = false }
            )
        }

        // Compact / Medium Page Thumbnails Modal Sheet
        if (!isExpandedLayout && showThumbnailsSheet && readyDoc != null) {
            PageThumbnailsBottomSheet(
                uriString = readyDoc.uriString,
                reloadVersion = pdfReloadVersion,
                pageCount = readyDoc.pageCount,
                pageSizes = readyDoc.pageSizes,
                currentPageIndex = currentPageIndex,
                bookmarkedPages = bookmarkedPages,
                loadThumbnail = { pageIdx ->
                    viewModel.loadPageThumbnail(readyDoc.uriString, pageIdx)
                },
                onSelectPage = { targetPage ->
                    showThumbnailsSheet = false
                    jumpTargetPage = targetPage
                    pdfRendererView?.jumpToPage(targetPage)
                    viewModel.onPageVisible(targetPage)
                },
                onDismiss = { showThumbnailsSheet = false }
            )
        }
    }
}

@Composable
private fun ReaderBottomOverlay(
    currentPageIndex: Int,
    pageCount: Int,
    zoomScale: Float,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onJumpToPage: (Int) -> Unit,
    onOpenThumbnails: () -> Unit,
    onQuickAskClick: () -> Unit,
    showQuickAiPill: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .clip(CircleShape)
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onOpenThumbnails)
                        .testTag("page_thumbnails_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GridView,
                            contentDescription = stringResource(R.string.action_page_thumbnails),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "${currentPageIndex + 1}/$pageCount",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                if (pageCount > 1) {
                    Slider(
                        value = currentPageIndex.toFloat(),
                        onValueChange = { value ->
                            onJumpToPage(value.roundToInt().coerceIn(0, pageCount - 1))
                        },
                        valueRange = 0f..(pageCount - 1).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("page_scrubber")
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                IconButton(
                    onClick = onZoomOut,
                    enabled = zoomScale > 1.02f,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.Remove,
                        contentDescription = "Zoom out",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onZoomIn,
                    enabled = zoomScale < 3.45f,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Zoom in",
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(
                    visible = showQuickAiPill,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onQuickAskClick)
                            .testTag("quick_ask_pdf_pill")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = "Ask PDF",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_ask_pdf),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookmarksBottomSheet(
    bookmarks: List<PdfBookmarkEntity>,
    onSelectBookmark: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Bookmarks",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            bookmarks.forEach { bookmark ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectBookmark(bookmark.pageIndex) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = bookmark.label,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
