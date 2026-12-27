package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.live.LiveAiEngine
import com.example.live.LiveCaptionForegroundService
import com.example.live.LiveCaptureMode
import com.example.ui.components.GlassNavItem
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassBottomBar
import com.example.ui.components.LiquidGlassNavRail
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.LiveBrowserOverlay
import com.example.ui.screens.LiveCaptionScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudioHomeScreen
import com.example.ui.theme.JimakuLabTheme
import androidx.compose.ui.graphics.Color
import com.example.viewmodel.EditorViewModel
import com.example.viewmodel.LiveCaptionViewModel
import com.example.viewmodel.LiveEvent
import com.example.viewmodel.StudioEvent
import com.example.viewmodel.StudioViewModel
import kotlinx.coroutines.launch

object AppRoutes {
    const val STUDIO = "studio"
    const val LIVE = "live"
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val EDITOR = "editor/{projectId}?autoStart={autoStart}"

    fun editorRoute(projectId: Long, autoStart: Boolean = false): String =
        "editor/$projectId?autoStart=$autoStart"
}

private data class ActiveLiveBrowser(
    val name: String,
    val url: String
)

private data class TopLevelDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val topLevelDestinations = listOf(
    TopLevelDestination(
        route = AppRoutes.STUDIO,
        labelRes = R.string.nav_studio,
        selectedIcon = Icons.Rounded.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        testTag = "nav_studio"
    ),
    TopLevelDestination(
        route = AppRoutes.LIVE,
        labelRes = R.string.nav_live,
        selectedIcon = Icons.Rounded.GraphicEq,
        unselectedIcon = Icons.Outlined.GraphicEq,
        testTag = "nav_live"
    ),
    TopLevelDestination(
        route = AppRoutes.LIBRARY,
        labelRes = R.string.nav_library,
        selectedIcon = Icons.Rounded.VideoLibrary,
        unselectedIcon = Icons.Outlined.VideoLibrary,
        testTag = "nav_library"
    ),
    TopLevelDestination(
        route = AppRoutes.SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Rounded.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings"
    )
)

class MainActivity : ComponentActivity() {

    private lateinit var appContainer: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before UI, ViewModels, or Firebase calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        appContainer = AppContainer(applicationContext)

        setContent {
            JimakuLabTheme(darkTheme = true) {
                JimakuLabApp(appContainer = appContainer)
            }
        }
    }
}

@Composable
fun JimakuLabApp(appContainer: AppContainer) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val studioViewModel: StudioViewModel = viewModel(
        factory = StudioViewModel.Factory(
            repository = appContainer.transcriptionRepository,
            preferencesRepository = appContainer.preferencesRepository
        )
    )
    val liveViewModel: LiveCaptionViewModel = viewModel(
        factory = LiveCaptionViewModel.Factory(
            repository = appContainer.transcriptionRepository,
            preferencesRepository = appContainer.preferencesRepository
        )
    )

    val projects by studioViewModel.projects.collectAsStateWithLifecycle()
    val preferences by studioViewModel.preferences.collectAsStateWithLifecycle()
    val isImporting by studioViewModel.isImporting.collectAsStateWithLifecycle()
    val librarySearchQuery by studioViewModel.librarySearchQuery.collectAsStateWithLifecycle()
    val libraryStatusFilter by studioViewModel.libraryStatusFilter.collectAsStateWithLifecycle()
    val downloadedModels by studioViewModel.downloadedModels.collectAsStateWithLifecycle()
    val downloadingModels by studioViewModel.downloadingModels.collectAsStateWithLifecycle()
    val speechPackStatuses by studioViewModel.speechPackStatuses.collectAsStateWithLifecycle()
    val downloadingSpeechPacks by studioViewModel.downloadingSpeechPacks.collectAsStateWithLifecycle()
    val speechPackProgress by studioViewModel.speechPackProgress.collectAsStateWithLifecycle()
    val liveState by liveViewModel.liveState.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    var hasOverlayPermission by remember {
        mutableStateOf(Settings.canDrawOverlays(context))
    }
    LaunchedEffect(Unit) {
        studioViewModel.refreshDownloadedModels()
        studioViewModel.refreshSpeechPackStatuses(context)
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = Settings.canDrawOverlays(context)
                studioViewModel.refreshDownloadedModels()
                studioViewModel.refreshSpeechPackStatuses(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val requestOverlayPermission: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("端末の「アプリの上に表示」設定画面を開けませんでした。")
            }
        }
    }

    var activeBrowser by remember { mutableStateOf<ActiveLiveBrowser?>(null) }

    val startLiveService: (LiveCaptureMode, Int, Intent?) -> Unit = { mode, resultCode, resultData ->
        val showOverlayNow = liveState.overlayEnabled && Settings.canDrawOverlays(context)
        val intent = Intent(context, LiveCaptionForegroundService::class.java).apply {
            action = LiveCaptionForegroundService.ACTION_START
            putExtra(LiveCaptionForegroundService.EXTRA_MODE, mode.name)
            putExtra(LiveCaptionForegroundService.EXTRA_ENGINE, liveState.aiEngine.name)
            putExtra(LiveCaptionForegroundService.EXTRA_SOURCE_LANG, liveState.sourceLanguage)
            putExtra(LiveCaptionForegroundService.EXTRA_TARGET_LANG, liveState.targetLanguage)
            putExtra(LiveCaptionForegroundService.EXTRA_PROMPT_HINT, preferences.whisperPromptHint)
            putExtra(LiveCaptionForegroundService.EXTRA_SHOW_OVERLAY, showOverlayNow)
            putExtra(LiveCaptionForegroundService.EXTRA_FONT_SIZE_SP, preferences.subtitleFontSizeSp)
            putExtra(LiveCaptionForegroundService.EXTRA_TRANSCRIPTION_ONLY, liveState.transcriptionOnly)
            if (mode == LiveCaptureMode.INTERNAL_AUDIO && resultData != null) {
                putExtra(LiveCaptionForegroundService.EXTRA_RESULT_CODE, resultCode)
                putExtra(LiveCaptionForegroundService.EXTRA_RESULT_DATA, resultData)
            }
        }
        ContextCompat.startForegroundService(context, intent)
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            startLiveService(LiveCaptureMode.INTERNAL_AUDIO, result.resultCode, result.data)
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("音声共有がキャンセルされました。マイク集音モードも利用できます。")
            }
        }
    }

    val launchCaptureForCurrentMode: () -> Unit = {
        val mode = liveState.captureMode
        if (mode == LiveCaptureMode.INTERNAL_AUDIO) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val projectionManager =
                    context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
            } else {
                liveViewModel.selectCaptureMode(LiveCaptureMode.MICROPHONE)
                startLiveService(LiveCaptureMode.MICROPHONE, Activity.RESULT_CANCELED, null)
            }
        } else {
            startLiveService(LiveCaptureMode.MICROPHONE, Activity.RESULT_CANCELED, null)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val audioGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        if (audioGranted) {
            launchCaptureForCurrentMode()
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.live_permission_required))
            }
        }
    }

    val requestStartLiveCapture: () -> Unit = {
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isEmpty()) {
            launchCaptureForCurrentMode()
        } else {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    val stopLiveCapture: () -> Unit = {
        LiveCaptionForegroundService.stop(context)
    }

    // Zero-permission Android Photo Picker for video selection (Play Policy compliant)
    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            studioViewModel.onVideoSelected(uri)
        }
    }

    val openVideoPicker = {
        pickVideoLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
        )
    }

    LaunchedEffect(Unit) {
        studioViewModel.events.collect { event ->
            when (event) {
                is StudioEvent.OpenEditor -> {
                    navController.navigate(
                        AppRoutes.editorRoute(event.projectId, event.autoStartTranscribe)
                    ) {
                        launchSingleTop = true
                    }
                }
                is StudioEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        liveViewModel.events.collect { event ->
            when (event) {
                is LiveEvent.SavedToProject -> {
                    navController.navigate(
                        AppRoutes.editorRoute(event.projectId, false)
                    ) {
                        launchSingleTop = true
                    }
                }
                is LiveEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
            }
        }
    }

    val browserState = activeBrowser
    if (browserState != null) {
        LiveBrowserOverlay(
            initialUrl = browserState.url,
            platformName = browserState.name,
            liveState = liveState,
            subtitleFontSizeSp = preferences.subtitleFontSizeSp,
            onStartCapture = requestStartLiveCapture,
            onStopCapture = stopLiveCapture,
            onClose = { activeBrowser = null }
        )
        return
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showChrome = currentRoute in topLevelDestinations.map { it.route }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 840.dp && showChrome

        val navHostContent: @Composable (Modifier) -> Unit = { mod ->
            NavHost(
                navController = navController,
                startDestination = AppRoutes.STUDIO,
                modifier = mod
            ) {
                composable(AppRoutes.STUDIO) {
                    StudioHomeScreen(
                        projects = projects,
                        preferences = preferences,
                        isImporting = isImporting,
                        onPickVideo = openVideoPicker,
                        onOpenProject = { id ->
                            navController.navigate(AppRoutes.editorRoute(id, false))
                        },
                        onDeleteProject = studioViewModel::deleteProject,
                        onOpenLibrary = {
                            navController.navigate(AppRoutes.LIBRARY) {
                                popUpTo(AppRoutes.STUDIO) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onSelectDefaultSource = studioViewModel::setDefaultSourceLanguage,
                        onSelectDefaultTarget = studioViewModel::setDefaultTargetLanguage
                    )
                }

                composable(AppRoutes.LIVE) {
                    LiveCaptionScreen(
                        liveState = liveState,
                        subtitleFontSizeSp = preferences.subtitleFontSizeSp,
                        hasOverlayPermission = hasOverlayPermission,
                        onRequestOverlayPermission = requestOverlayPermission,
                        onToggleOverlayEnabled = { enabled ->
                            liveViewModel.setOverlayEnabled(enabled)
                            if (liveState.isRunning && hasOverlayPermission) {
                                LiveCaptionForegroundService.setOverlayVisible(
                                    context,
                                    enabled,
                                    preferences.subtitleFontSizeSp
                                )
                            }
                        },
                        onToggleOverlayVisible = {
                            if (hasOverlayPermission) {
                                LiveCaptionForegroundService.setOverlayVisible(
                                    context,
                                    !liveState.overlayVisible,
                                    preferences.subtitleFontSizeSp
                                )
                            } else {
                                requestOverlayPermission()
                            }
                        },
                        onSelectAiEngine = liveViewModel::selectAiEngine,
                        onSelectCaptureMode = liveViewModel::selectCaptureMode,
                        onToggleTranscriptionOnly = liveViewModel::setTranscriptionOnly,
                        onSelectSourceLanguage = liveViewModel::updateSourceLanguage,
                        onSelectTargetLanguage = liveViewModel::updateTargetLanguage,
                        onStartCapture = requestStartLiveCapture,
                        onStopCapture = stopLiveCapture,
                        onOpenBrowser = { name, url ->
                            activeBrowser = ActiveLiveBrowser(name = name, url = url)
                        },
                        onSaveSession = liveViewModel::saveSessionToLibrary,
                        onClearHistory = liveViewModel::clearHistory,
                        onDismissError = liveViewModel::dismissError
                    )
                }

                composable(AppRoutes.LIBRARY) {
                    LibraryScreen(
                        projects = projects,
                        searchQuery = librarySearchQuery,
                        statusFilter = libraryStatusFilter,
                        onSearchQueryChange = studioViewModel::updateSearchQuery,
                        onStatusFilterChange = studioViewModel::updateStatusFilter,
                        onPickVideo = openVideoPicker,
                        onOpenProject = { id ->
                            navController.navigate(AppRoutes.editorRoute(id, false))
                        },
                        onDeleteProject = studioViewModel::deleteProject
                    )
                }

                composable(AppRoutes.SETTINGS) {
                    SettingsScreen(
                        preferences = preferences,
                        downloadedModels = downloadedModels,
                        downloadingModels = downloadingModels,
                        speechPackStatuses = speechPackStatuses,
                        downloadingSpeechPacks = downloadingSpeechPacks,
                        speechPackProgress = speechPackProgress,
                        onRefreshPacks = {
                            studioViewModel.refreshDownloadedModels()
                            studioViewModel.refreshSpeechPackStatuses(context)
                        },
                        onDownloadSpeechPack = { code ->
                            studioViewModel.downloadSpeechPack(context, code)
                        },
                        onToggleUseOnDeviceTranslation = studioViewModel::setUseOnDeviceTranslation,
                        onToggleTranscriptionOnly = studioViewModel::setTranscriptionOnly,
                        onDownloadModel = studioViewModel::downloadOnDeviceModel,
                        onDeleteModel = studioViewModel::deleteOnDeviceModel,
                        onSelectDefaultSource = studioViewModel::setDefaultSourceLanguage,
                        onSelectDefaultTarget = studioViewModel::setDefaultTargetLanguage,
                        onFontSizeChange = studioViewModel::setSubtitleFontSize,
                        onShowBackgroundChange = studioViewModel::setShowSubtitleBackground,
                        onWhisperPromptHintChange = studioViewModel::setWhisperPromptHint
                    )
                }

                composable(
                    route = AppRoutes.EDITOR,
                    arguments = listOf(
                        navArgument("projectId") { type = NavType.LongType },
                        navArgument("autoStart") {
                            type = NavType.BoolType
                            defaultValue = false
                        }
                    )
                ) { entry ->
                    val projectId = entry.arguments?.getLong("projectId") ?: 0L
                    val autoStart = entry.arguments?.getBoolean("autoStart") ?: false
                    val editorViewModel: EditorViewModel = viewModel(
                        key = "editor_$projectId",
                        factory = EditorViewModel.Factory(
                            projectId = projectId,
                            autoStartTranscribe = autoStart,
                            repository = appContainer.transcriptionRepository,
                            preferencesRepository = appContainer.preferencesRepository
                        )
                    )
                    EditorScreen(
                        viewModel = editorViewModel,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
            }
        }

        val glassNavItems = topLevelDestinations.map { dest ->
            GlassNavItem(
                route = dest.route,
                label = stringResource(dest.labelRes),
                selectedIcon = dest.selectedIcon,
                unselectedIcon = dest.unselectedIcon,
                testTag = dest.testTag
            )
        }
        val navigateTopLevel: (String) -> Unit = { route ->
            navController.navigate(route) {
                popUpTo(AppRoutes.STUDIO) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }

        LiquidGlassBackdrop(modifier = Modifier.fillMaxSize()) {
            if (useNavRail) {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        LiquidGlassNavRail(
                            items = glassNavItems,
                            currentRoute = currentRoute,
                            onNavigate = navigateTopLevel
                        )
                        navHostContent(Modifier.weight(1f).fillMaxSize())
                    }
                }
            } else {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        navHostContent(Modifier.fillMaxSize())
                        if (showChrome) {
                            LiquidGlassBottomBar(
                                items = glassNavItems,
                                currentRoute = currentRoute,
                                onNavigate = navigateTopLevel,
                                modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
                            )
                        }
                    }
                }
            }
        }
    }
}
