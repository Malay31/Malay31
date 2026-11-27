package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.pdf.NewPdfPageDraft
import com.example.pdf.PdfPageFormat
import com.example.pdf.PdfPaperTemplate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatePdfScreen(
    isCreating: Boolean,
    onNavigateBack: () -> Unit,
    onCreatePdf: (
        title: String,
        format: PdfPageFormat,
        template: PdfPaperTemplate,
        pages: List<NewPdfPageDraft>,
        openAfterCreate: Boolean
    ) -> Unit
) {
    var title by rememberSaveable { mutableStateOf("Untitled Note") }
    var selectedFormat by rememberSaveable { mutableStateOf(PdfPageFormat.A4) }
    var selectedTemplate by rememberSaveable { mutableStateOf(PdfPaperTemplate.LINED) }
    val pages = remember {
        mutableStateListOf(
            NewPdfPageDraft(
                id = "page_1",
                heading = "",
                body = ""
            )
        )
    }
    var selectedPageIndex by rememberSaveable { mutableIntStateOf(0) }
    val safePageIdx = selectedPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val activePage = pages[safePageIdx]

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        enabled = !isCreating,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("create_pdf_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.action_new_pdf),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${pages.size} ${if (pages.size == 1) "page" else "pages"} • ${selectedFormat.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    Button(
                        onClick = {
                            onCreatePdf(
                                title,
                                selectedFormat,
                                selectedTemplate,
                                pages.toList(),
                                true
                            )
                        },
                        enabled = !isCreating,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("save_new_pdf_button")
                    ) {
                        if (isCreating) {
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
                        Text("Create & Open", style = MaterialTheme.typography.labelLarge)
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 780.dp)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Title input
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("PDF File Name") },
                    placeholder = { Text("e.g., Meeting Notes") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_pdf_title_input")
                )

                // Template & Format controls
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paper Style",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        PdfPaperTemplate.entries.forEach { template ->
                            FilterChip(
                                selected = selectedTemplate == template,
                                onClick = { selectedTemplate = template },
                                label = { Text(template.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }

                    Text(
                        text = "Page Size",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PdfPageFormat.entries.forEach { format ->
                            FilterChip(
                                selected = selectedFormat == format,
                                onClick = { selectedFormat = format },
                                label = { Text(format.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            )
                        }
                    }
                }

                // Page switcher strip
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    pages.forEachIndexed { index, _ ->
                        FilterChip(
                            selected = safePageIdx == index,
                            onClick = { selectedPageIndex = index },
                            label = { Text("Page ${index + 1}") },
                            modifier = Modifier.testTag("new_pdf_page_tab_$index")
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val newId = "page_${System.currentTimeMillis()}"
                            pages.add(NewPdfPageDraft(id = newId))
                            selectedPageIndex = pages.lastIndex
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("new_pdf_add_page_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Page", style = MaterialTheme.typography.labelMedium)
                    }
                }

                // Paper Sheet Editor
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(18.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .drawPaperPreview(selectedTemplate)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.NoteAdd,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Page ${safePageIdx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF57534E),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (pages.size > 1) {
                                IconButton(
                                    onClick = {
                                        pages.removeAt(safePageIdx)
                                        selectedPageIndex = (safePageIdx - 1).coerceAtLeast(0)
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Delete page",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = activePage.heading,
                            onValueChange = { updated ->
                                pages[safePageIdx] = activePage.copy(heading = updated)
                            },
                            placeholder = {
                                Text(
                                    text = if (safePageIdx == 0) {
                                        "Page heading (defaults to title)…"
                                    } else {
                                        "Optional section heading…"
                                    },
                                    color = Color(0xFF78716C)
                                )
                            },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color(0xFF1C1917),
                                unfocusedTextColor = Color(0xFF1C1917),
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = Color(0xFFD6D0C4)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("new_pdf_heading_input")
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))

                        OutlinedTextField(
                            value = activePage.body,
                            onValueChange = { updated ->
                                pages[safePageIdx] = activePage.copy(body = updated)
                            },
                            placeholder = {
                                Text(
                                    text = "Write your notes, outline, or document text here…",
                                    color = Color(0xFF78716C)
                                )
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color(0xFF1C1917),
                                unfocusedTextColor = Color(0xFF1C1917),
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 260.dp)
                                .testTag("new_pdf_body_input")
                        )
                    }
                }

                // Bottom actions
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            onCreatePdf(
                                title,
                                selectedFormat,
                                selectedTemplate,
                                pages.toList(),
                                false
                            )
                        },
                        enabled = !isCreating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                    ) {
                        Text("Save to Library")
                    }

                    Button(
                        onClick = {
                            onCreatePdf(
                                title,
                                selectedFormat,
                                selectedTemplate,
                                pages.toList(),
                                true
                            )
                        },
                        enabled = !isCreating,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                    ) {
                        Text("Create & Open")
                    }
                }
            }
        }
    }
}

private fun Modifier.drawPaperPreview(template: PdfPaperTemplate): Modifier = this.drawBehind {
    val lineColor = Color(0xFFEAECEF)
    when (template) {
        PdfPaperTemplate.BLANK -> Unit
        PdfPaperTemplate.LINED -> {
            val step = 28.dp.toPx()
            var y = 136.dp.toPx()
            while (y < size.height - 16.dp.toPx()) {
                drawLine(
                    color = lineColor,
                    start = Offset(20.dp.toPx(), y),
                    end = Offset(size.width - 20.dp.toPx(), y),
                    strokeWidth = 1.dp.toPx()
                )
                y += step
            }
        }
        PdfPaperTemplate.GRID -> {
            val step = 24.dp.toPx()
            var x = step
            while (x < size.width) {
                drawLine(
                    color = lineColor,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 0.8.dp.toPx()
                )
                x += step
            }
            var y = step
            while (y < size.height) {
                drawLine(
                    color = lineColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 0.8.dp.toPx()
                )
                y += step
            }
        }
        PdfPaperTemplate.STRUCTURED -> {
            drawRect(
                color = Color(0xFFFCF6F3),
                topLeft = Offset.Zero,
                size = Size(size.width, 130.dp.toPx())
            )
        }
    }
}
