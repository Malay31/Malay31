package com.example

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ai.configureAppCheck
import com.example.data.ThemeMode
import com.example.data.resolveIsDarkTheme
import com.example.ui.screens.CreatePdfScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.StartupLoadingScreen
import com.example.ui.state.LibraryViewModel
import com.example.ui.state.ReaderViewModel
import com.example.ui.state.StartupViewModel
import com.example.ui.state.ThemeViewModel
import com.example.ui.theme.FolioPdfTheme

private const val ROUTE_LIBRARY = "library"
private const val ROUTE_CREATE_PDF = "create_pdf"
private const val ROUTE_READER = "reader/{encodedUri}"

class MainActivity : ComponentActivity() {

    private var incomingPdfUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        incomingPdfUri = extractPdfUri(intent)

        enableEdgeToEdge()
        setContent {
            val themeViewModel: ThemeViewModel = viewModel()
            val themeMode by themeViewModel.themeMode.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val useDarkTheme = resolveIsDarkTheme(themeMode, systemDark)

            LaunchedEffect(useDarkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        AndroidColor.TRANSPARENT,
                        AndroidColor.TRANSPARENT
                    ) { useDarkTheme },
                    navigationBarStyle = SystemBarStyle.auto(
                        AndroidColor.TRANSPARENT,
                        AndroidColor.TRANSPARENT
                    ) { useDarkTheme }
                )
            }

            FolioPdfTheme(darkTheme = useDarkTheme) {
                FolioAppRoot(
                    themeMode = themeMode,
                    onSelectThemeMode = themeViewModel::setThemeMode,
                    incomingUri = incomingPdfUri,
                    onConsumeIncomingUri = { incomingPdfUri = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractPdfUri(intent)?.let { uri ->
            incomingPdfUri = uri
        }
    }

    private fun extractPdfUri(intent: Intent?): Uri? {
        if (intent?.action == Intent.ACTION_VIEW) {
            return intent.data
        }
        return null
    }
}

@Composable
private fun FolioAppRoot(
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    incomingUri: Uri?,
    onConsumeIncomingUri: () -> Unit
) {
    val startupViewModel: StartupViewModel = viewModel()
    val libraryViewModel: LibraryViewModel = viewModel()
    val readerViewModel: ReaderViewModel = viewModel()

    val startupState by startupViewModel.uiState.collectAsStateWithLifecycle()

    AnimatedContent(
        targetState = startupState.isReady,
        transitionSpec = {
            fadeIn(animationSpec = tween(420)) togetherWith fadeOut(animationSpec = tween(320))
        },
        label = "startup_to_app_transition"
    ) { isReady ->
        if (!isReady) {
            StartupLoadingScreen(state = startupState)
        } else {
            FolioNavHost(
                libraryViewModel = libraryViewModel,
                readerViewModel = readerViewModel,
                themeMode = themeMode,
                onSelectThemeMode = onSelectThemeMode,
                incomingUri = incomingUri,
                onConsumeIncomingUri = onConsumeIncomingUri
            )
        }
    }
}

@Composable
private fun FolioNavHost(
    libraryViewModel: LibraryViewModel,
    readerViewModel: ReaderViewModel,
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    incomingUri: Uri?,
    onConsumeIncomingUri: () -> Unit
) {
    val navController = rememberNavController()

    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            libraryViewModel.persistUriPermission(incomingUri)
            val encoded = Uri.encode(incomingUri.toString())
            navController.navigate("reader/$encoded") {
                launchSingleTop = true
            }
            onConsumeIncomingUri()
        }
    }

    NavHost(
        navController = navController,
        startDestination = ROUTE_LIBRARY
    ) {
        composable(ROUTE_LIBRARY) {
            LibraryScreen(
                viewModel = libraryViewModel,
                themeMode = themeMode,
                onSelectThemeMode = onSelectThemeMode,
                onOpenDocument = { uri ->
                    val encoded = Uri.encode(uri.toString())
                    navController.navigate("reader/$encoded")
                },
                onCreatePdfClick = {
                    navController.navigate(ROUTE_CREATE_PDF)
                }
            )
        }

        composable(ROUTE_CREATE_PDF) {
            val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()
            CreatePdfScreen(
                isCreating = libraryState.isCreatingPdf,
                onNavigateBack = { navController.popBackStack() },
                onCreatePdf = { title, format, template, pages, openAfterCreate ->
                    libraryViewModel.createNewPdf(
                        title = title,
                        format = format,
                        template = template,
                        pages = pages,
                        openAfterCreate = openAfterCreate,
                        onCreated = { createdUri ->
                            val encoded = Uri.encode(createdUri.toString())
                            navController.navigate("reader/$encoded") {
                                popUpTo(ROUTE_LIBRARY)
                            }
                        }
                    )
                    if (!openAfterCreate) {
                        navController.popBackStack()
                    }
                }
            )
        }

        composable(
            route = ROUTE_READER,
            arguments = listOf(navArgument("encodedUri") { type = NavType.StringType })
        ) { backStackEntry ->
            val encodedUri = backStackEntry.arguments?.getString("encodedUri").orEmpty()
            val decodedUri = Uri.decode(encodedUri)
            ReaderScreen(
                uriString = decodedUri,
                viewModel = readerViewModel,
                themeMode = themeMode,
                onSelectThemeMode = onSelectThemeMode,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
