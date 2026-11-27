package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.pdf.PdfPageSize
import com.example.ai.SummaryStyle
import com.example.ui.components.ThemeToggleButton
import com.example.ui.screens.AiCompanionPanel
import com.example.ui.screens.PageThumbnailsSidebar
import com.example.ui.theme.FolioPdfTheme
import com.example.ui.theme.LocalFolioDarkTheme
import com.example.data.FolioDatabase
import com.example.data.PdfLibraryRepository
import com.example.data.PdfSummary
import com.example.data.ThemeMode
import com.example.data.ThemePreferencesRepository
import com.example.data.resolveIsDarkTheme
import com.example.pdf.NewPdfPageDraft
import com.example.pdf.PdfEditorEngine
import com.example.pdf.PdfPageEditData
import com.example.pdf.PdfPageFormat
import com.example.pdf.PdfPaperTemplate
import com.example.pdf.PdfStrokeAnnotation
import com.example.pdf.PdfTextAnnotation
import com.example.ui.state.ChatUiState
import com.example.ui.state.LibraryViewModel
import com.example.ui.state.StartupViewModel
import com.example.ui.state.SummaryUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:org.junit.Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Folio PDF", appName)
  }

  @Test
  fun `pdf summary json roundtrip preserves fields`() {
    val original = PdfSummary(
      title = "Quarterly Report",
      documentType = "Report",
      tldr = "Revenue grew steadily across all regions.",
      keyTakeaways = listOf("Point 1", "Point 2"),
      actionItems = listOf("Review budget by Friday"),
      keyTopics = listOf("Finance", "Growth"),
      scopeLabel = "Full Document"
    )
    val restored = PdfSummary.fromJsonString(original.toJsonString())
    assertEquals(original, restored)
  }

  @Test
  fun `startup loading screen duration is 10 seconds`() {
    assertEquals(10_000L, StartupViewModel.STARTUP_DURATION_MS)
  }

  @Test
  fun `imported pdf filename sanitizes special characters`() {
    val uri = Uri.parse("content://com.android.providers.downloads/document/42")
    val fileName = LibraryViewModel.buildImportedFileName("My Report (Final)!.pdf", uri)
    assertTrue(fileName.startsWith("My_Report__Final"))
    assertTrue(fileName.endsWith(".pdf"))
  }

  @Test
  fun `recent documents saves and returns last 5 opened pdfs from Room`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, FolioDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val repo = PdfLibraryRepository(db.pdfDocumentDao(), db.pdfBookmarkDao())

      // Imported-only document should not appear in Recent Documents until opened
      repo.recordImportedDocument(
        uriString = "file:///imported_only.pdf",
        displayName = "Imported Only.pdf",
        fileSizeBytes = 1024L,
        pageCount = 4
      )

      for (i in 1..7) {
        repo.recordOpenedDocument(
          uriString = "file:///doc_$i.pdf",
          displayName = "Document $i.pdf",
          fileSizeBytes = 2048L * i,
          pageCount = i + 2,
          openedAt = 1000L * i
        )
      }

      val recent = repo.observeRecentDocuments().first()
      assertEquals(5, recent.size)
      assertEquals(
        listOf("Document 7.pdf", "Document 6.pdf", "Document 5.pdf", "Document 4.pdf", "Document 3.pdf"),
        recent.map { it.displayName }
      )

      // Re-opening an older document brings it to the top of Recent Documents
      repo.markDocumentOpened("file:///doc_1.pdf", openedAt = 10_000L)
      val updatedRecent = repo.observeRecentDocuments().first()
      assertEquals(5, updatedRecent.size)
      assertEquals("Document 1.pdf", updatedRecent.first().displayName)
    } finally {
      db.close()
    }
  }

  @Test
  fun `toggleFavorite persists favorite flag in Room`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, FolioDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val repo = PdfLibraryRepository(db.pdfDocumentDao(), db.pdfBookmarkDao())
      val uri = "file:///fav_doc.pdf"
      repo.recordOpenedDocument(
        uriString = uri,
        displayName = "Favorite Doc.pdf",
        fileSizeBytes = 4096L,
        pageCount = 5
      )

      assertFalse(repo.observeDocument(uri).first()!!.isFavorite)
      repo.toggleFavorite(uri, currentlyFavorite = false)
      assertTrue(repo.observeDocument(uri).first()!!.isFavorite)
      repo.toggleFavorite(uri, currentlyFavorite = true)
      assertFalse(repo.observeDocument(uri).first()!!.isFavorite)
    } finally {
      db.close()
    }
  }

  @Test
  fun `renameDocument, updateDocumentMetrics, and PdfEditUiState work cleanly`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, FolioDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val repo = PdfLibraryRepository(db.pdfDocumentDao(), db.pdfBookmarkDao())
      val uri = "file:///editable.pdf"
      repo.recordOpenedDocument(
        uriString = uri,
        displayName = "Draft.pdf",
        fileSizeBytes = 1200L,
        pageCount = 2
      )

      repo.renameDocument(uri, "Final Proposal.pdf")
      repo.updateDocumentMetrics(uri, pageCount = 3, fileSizeBytes = 3600L)

      val updated = repo.observeDocument(uri).first()!!
      assertEquals("Final Proposal.pdf", updated.displayName)
      assertEquals(3, updated.pageCount)
      assertEquals(3600L, updated.fileSizeBytes)

      // Verify unique filename generation avoids collisions
      val tempDir = File(context.cacheDir, "test_unique_names").apply { mkdirs() }
      val existing = File(tempDir, "Notes.pdf").apply { writeText("stub") }
      val uniqueName = PdfEditorEngine.buildUniqueFileName("Notes", tempDir)
      assertEquals("Notes_1.pdf", uniqueName)
      existing.delete()
      tempDir.delete()

      // Verify edit state tracking
      val editState = com.example.ui.state.PdfEditUiState(
        isEditMode = true,
        editingPageIndex = 0,
        addedPagesTemplates = listOf(PdfPaperTemplate.LINED),
        editsByPage = mapOf(
          0 to PdfPageEditData(
            strokes = listOf(
              PdfStrokeAnnotation(
                points = listOf(0.1f to 0.2f, 0.4f to 0.5f),
                colorArgb = Color.RED,
                strokeWidthRatio = 0.005f,
                isHighlighter = false
              )
            ),
            textNotes = listOf(
              PdfTextAnnotation(
                id = "n1",
                xRatio = 0.2f,
                yRatio = 0.3f,
                text = "Approved",
                colorArgb = Color.BLUE,
                fontSizeRatio = 0.024f
              )
            )
          )
        )
      )
      assertEquals(3, editState.totalPageCount(originalPageCount = 2))
      assertTrue(editState.hasUnsavedChanges())
    } finally {
      db.close()
    }
  }

  @Test
  fun `page thumbnails sidebar renders previews and navigates on tap`() {
    var selectedPage = -1
    val stubBitmap = Bitmap.createBitmap(120, 160, Bitmap.Config.RGB_565)

    composeTestRule.setContent {
      FolioPdfTheme {
        PageThumbnailsSidebar(
          uriString = "file:///long_report.pdf",
          reloadVersion = 0,
          pageCount = 6,
          pageSizes = List(6) { PdfPageSize(595, 842) },
          currentPageIndex = 0,
          bookmarkedPages = setOf(2),
          loadThumbnail = { stubBitmap },
          onSelectPage = { selectedPage = it },
          onClose = {}
        )
      }
    }

    composeTestRule.onNodeWithTag("thumbnails_sidebar").assertIsDisplayed()
    composeTestRule.onNodeWithText("6 pages").assertIsDisplayed()
    composeTestRule.onNodeWithTag("thumbnail_item_0").assertIsDisplayed()
    composeTestRule.onNodeWithTag("thumbnails_sidebar_list").performScrollToIndex(5)
    composeTestRule.onNodeWithTag("thumbnail_item_5").performClick()
    composeTestRule.runOnIdle {
      assertEquals(5, selectedPage)
    }
  }

  @Test
  fun `pdf summary export text and filename sanitize and format cleanly`() {
    val summary = PdfSummary(
      title = "Q4 Strategy Overview",
      documentType = "Brief",
      tldr = "Focus shifts to retention and reliability.",
      keyTakeaways = listOf("Retention up 12%", "Latency reduced"),
      actionItems = listOf("Publish Q1 roadmap"),
      keyTopics = listOf("Strategy", "Product"),
      scopeLabel = "Full Document"
    )

    val exportText = summary.toExportText("Q4 Report (Final).pdf")
    assertTrue(exportText.contains("Q4 Strategy Overview"))
    assertTrue(exportText.contains("Document: Q4 Report (Final).pdf"))
    assertTrue(exportText.contains("• Retention up 12%"))
    assertTrue(exportText.contains("• Publish Q1 roadmap"))
    assertTrue(exportText.contains("Topics: Strategy, Product"))

    val fileName = summary.buildExportFileName("Q4 Report (Final)!.pdf")
    assertEquals("Q4_Report_Final_summary.txt", fileName)
  }

  @Test
  fun `ai companion summary card triggers export and share actions`() {
    val summary = PdfSummary(
      title = "Contract Summary",
      documentType = "Agreement",
      tldr = "Twelve-month renewal with 30-day notice.",
      keyTakeaways = listOf("Auto-renews annually"),
      actionItems = listOf("Set reminder 45 days prior"),
      keyTopics = listOf("Legal"),
      scopeLabel = "Full Document"
    )
    var exportedSummary: PdfSummary? = null
    var sharedSummary: PdfSummary? = null

    composeTestRule.setContent {
      FolioPdfTheme {
        AiCompanionPanel(
          documentName = "Contract.pdf",
          currentPageIndex = 0,
          summaryState = SummaryUiState.Success(summary),
          summaryStyle = SummaryStyle.EXECUTIVE,
          summarizeFullDoc = true,
          chatState = ChatUiState(),
          onSelectSummaryStyle = {},
          onSelectFullDoc = {},
          onGenerateSummary = {},
          onSendChatMessage = {},
          onResetChat = {},
          onDismissChatError = {},
          onCopiedNotice = {},
          onExportSummary = { exportedSummary = it },
          onShareSummary = { sharedSummary = it }
        )
      }
    }

    composeTestRule.onNodeWithTag("share_summary_button").performScrollTo().assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("export_summary_button").performScrollTo().assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("copy_summary_button").performScrollTo().assertIsDisplayed()

    composeTestRule.runOnIdle {
      assertEquals(summary, sharedSummary)
      assertEquals(summary, exportedSummary)
    }
  }

  @Test
  fun `resolveIsDarkTheme follows system setting when mode is SYSTEM`() {
    assertFalse(resolveIsDarkTheme(ThemeMode.SYSTEM, isSystemDark = false))
    assertTrue(resolveIsDarkTheme(ThemeMode.SYSTEM, isSystemDark = true))
    assertFalse(resolveIsDarkTheme(ThemeMode.LIGHT, isSystemDark = true))
    assertTrue(resolveIsDarkTheme(ThemeMode.DARK, isSystemDark = false))
  }

  @Test
  fun `theme preferences repository persists theme mode in DataStore`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val testFile = File(context.cacheDir, "theme_prefs_test_${System.nanoTime()}.preferences_pb")
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val dataStore = PreferenceDataStoreFactory.create(
        scope = scope,
        produceFile = { testFile }
      )
      val repo = ThemePreferencesRepository(dataStore)

      assertEquals(ThemeMode.SYSTEM, repo.themeMode.first())
      repo.setThemeMode(ThemeMode.DARK)
      assertEquals(ThemeMode.DARK, repo.themeMode.first())
      repo.setThemeMode(ThemeMode.LIGHT)
      assertEquals(ThemeMode.LIGHT, repo.themeMode.first())
      repo.setThemeMode(ThemeMode.SYSTEM)
      assertEquals(ThemeMode.SYSTEM, repo.themeMode.first())
    } finally {
      scope.cancel()
      testFile.delete()
    }
  }

  @Test
  fun `system theme toggle switches FolioPdfTheme between light and dark modes`() {
    var observedDark = false
    var observedMode = ThemeMode.SYSTEM

    composeTestRule.setContent {
      var mode by remember { mutableStateOf(ThemeMode.SYSTEM) }
      val isDark = resolveIsDarkTheme(mode, isSystemDark = false)
      observedMode = mode
      observedDark = isDark

      FolioPdfTheme(darkTheme = isDark) {
        observedDark = LocalFolioDarkTheme.current
        ThemeToggleButton(
          themeMode = mode,
          isCurrentlyDark = LocalFolioDarkTheme.current,
          onSelectThemeMode = { mode = it }
        )
      }
    }

    composeTestRule.runOnIdle {
      assertEquals(ThemeMode.SYSTEM, observedMode)
      assertFalse(observedDark)
    }

    // Open theme menu and switch to Dark mode
    composeTestRule.onNodeWithTag("theme_toggle_button").performClick()
    composeTestRule.onNodeWithTag("theme_dark_option").assertIsDisplayed().performClick()
    composeTestRule.runOnIdle {
      assertEquals(ThemeMode.DARK, observedMode)
      assertTrue(observedDark)
    }

    // Re-open menu and toggle System theme back ON
    composeTestRule.onNodeWithTag("theme_toggle_button").performClick()
    composeTestRule.onNodeWithTag("theme_system_switch").assertIsDisplayed().performClick()
    composeTestRule.runOnIdle {
      assertEquals(ThemeMode.SYSTEM, observedMode)
      assertFalse(observedDark)
    }
  }
}
