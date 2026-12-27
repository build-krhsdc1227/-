package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.ClosedCaptionDisabled
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Forward5
import androidx.compose.material.icons.outlined.Replay5
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.local.SubtitleSegmentEntity
import com.example.data.model.ExportFormat
import com.example.data.model.SubtitleDisplayMode
import com.example.data.model.SubtitleFormatter
import com.example.data.model.SupportedLanguages
import com.example.ui.components.ErrorInlineBanner
import com.example.ui.components.StatusBadge
import com.example.ui.theme.StudioObsidian
import com.example.viewmodel.EditorEvent
import com.example.viewmodel.EditorViewModel
import com.example.viewmodel.ProcessingState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val projectData by viewModel.projectWithSegments.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val processingState by viewModel.processingState.collectAsStateWithLifecycle()
    val displayMode by viewModel.displayMode.collectAsStateWithLifecycle()
    val showOverlay by viewModel.showOverlay.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val exportFormat by viewModel.exportFormat.collectAsStateWithLifecycle()
    val exportLanguageMode by viewModel.exportLanguageMode.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var editingSegment by remember { mutableStateOf<SubtitleSegmentEntity?>(null) }
    var showAddSegmentDialog by remember { mutableStateOf(false) }
    var showDeleteProjectDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.saveExportToUri(uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is EditorEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is EditorEvent.ShareFileReady -> {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = event.mimeType
                        putExtra(Intent.EXTRA_STREAM, event.uri)
                        putExtra(Intent.EXTRA_SUBJECT, event.title)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(
                        Intent.createChooser(shareIntent, "字幕ファイルを共有")
                    )
                }
                EditorEvent.ProjectDeleted -> onNavigateBack()
            }
        }
    }

    val videoUriString = projectData?.project?.videoUri
    val exoPlayer = remember(videoUriString) {
        if (videoUriString.isNullOrBlank()) {
            null
        } else {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(Uri.parse(videoUriString)))
                prepare()
                playWhenReady = false
            }
        }
    }

    var isPlaying by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var totalDurationMs by remember { mutableLongStateOf(0L) }

    DisposableEffect(exoPlayer, lifecycleOwner) {
        if (exoPlayer == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        totalDurationMs = exoPlayer.duration.coerceAtLeast(0L)
                    }
                }
            }
            exoPlayer.addListener(listener)

            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE) {
                    exoPlayer.pause()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)

            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                exoPlayer.removeListener(listener)
                exoPlayer.release()
            }
        }
    }

    LaunchedEffect(exoPlayer, isPlaying) {
        while (exoPlayer != null) {
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (exoPlayer.duration > 0L) {
                totalDurationMs = exoPlayer.duration
            }
            delay(if (isPlaying) 120L else 400L)
        }
    }

    val sortedSegments = remember(projectData?.segments) {
        projectData?.segments.orEmpty().sortedWith(compareBy({ it.startMs }, { it.segmentIndex }))
    }

    val activeSegment by remember(sortedSegments) {
        derivedStateOf {
            sortedSegments.firstOrNull { seg ->
                currentPositionMs in seg.startMs..seg.endMs
            }
        }
    }

    val isBusy = processingState is ProcessingState.ExtractingAudio ||
        processingState is ProcessingState.Transcribing ||
        processingState is ProcessingState.Translating

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                title = {
                    Column(
                        modifier = Modifier
                            .clickable(enabled = projectData != null) { showRenameDialog = true }
                            .testTag("editor_title_button")
                    ) {
                        Text(
                            text = projectData?.project?.title ?: "読み込み中…",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        projectData?.project?.let { p ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StatusBadge(status = p.status)
                                if (p.detectedLanguage.isNotBlank()) {
                                    Text(
                                        text = p.detectedLanguage,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showDeleteProjectDialog = true },
                        modifier = Modifier.testTag("editor_delete_project_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = stringResource(R.string.cd_delete_project),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        val data = projectData
        if (data == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            val effectiveDuration = if (totalDurationMs > 0L) totalDurationMs else data.project.durationMs

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val isWide = maxWidth >= 840.dp

                val playerSection: @Composable (Modifier) -> Unit = { mod ->
                    VideoPlayerStage(
                        exoPlayer = exoPlayer,
                        activeSegment = activeSegment,
                        displayMode = displayMode,
                        showOverlay = showOverlay,
                        fontSizeSp = preferences.subtitleFontSizeSp,
                        showBg = preferences.showSubtitleBackground,
                        isPlaying = isPlaying,
                        currentPositionMs = currentPositionMs,
                        totalDurationMs = effectiveDuration,
                        onTogglePlay = {
                            exoPlayer?.let { p ->
                                if (p.isPlaying) p.pause() else p.play()
                            }
                        },
                        onSeekBy = { deltaMs ->
                            exoPlayer?.let { p ->
                                val target = (p.currentPosition + deltaMs).coerceIn(0L, effectiveDuration.coerceAtLeast(0L))
                                p.seekTo(target)
                                currentPositionMs = target
                            }
                        },
                        onSeekTo = { targetMs ->
                            exoPlayer?.let { p ->
                                p.seekTo(targetMs)
                                currentPositionMs = targetMs
                            }
                        },
                        onToggleOverlay = viewModel::toggleOverlay,
                        modifier = mod
                    )
                }

                val editorTabsSection: @Composable (Modifier) -> Unit = { mod ->
                    Column(modifier = mod) {
                        ProcessingBanner(
                            state = processingState,
                            onDismissError = viewModel::dismissError,
                            onRetry = {
                                if (sortedSegments.isEmpty()) viewModel.startTranscription()
                                else viewModel.startTranslation()
                            }
                        )

                        TabRow(
                            selectedTabIndex = selectedTab,
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.primary
                        ) {
                            listOf(
                                stringResource(R.string.editor_tab_subtitles),
                                stringResource(R.string.editor_tab_translate),
                                stringResource(R.string.editor_tab_export)
                            ).forEachIndexed { idx, label ->
                                Tab(
                                    selected = selectedTab == idx,
                                    onClick = { selectedTab = idx },
                                    text = {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    },
                                    modifier = Modifier.testTag("editor_tab_$idx")
                                )
                            }
                        }

                        when (selectedTab) {
                            0 -> SubtitleListTab(
                                segments = sortedSegments,
                                activeSegmentId = activeSegment?.id,
                                displayMode = displayMode,
                                searchQuery = searchQuery,
                                targetLanguageLabel = SupportedLanguages.targetLabel(data.project.targetLanguage),
                                isBusy = isBusy,
                                onDisplayModeChange = viewModel::setDisplayMode,
                                onSearchQueryChange = viewModel::setSearchQuery,
                                onTranscribe = viewModel::startTranscription,
                                onTranslate = { viewModel.startTranslation() },
                                onAddSegment = { showAddSegmentDialog = true },
                                onSeekToSegment = { seg ->
                                    exoPlayer?.seekTo(seg.startMs)
                                    currentPositionMs = seg.startMs
                                },
                                onEditSegment = { editingSegment = it },
                                onDeleteSegment = { viewModel.deleteSegment(it.id) },
                                modifier = Modifier.weight(1f)
                            )
                            1 -> EditorTranslateTab(
                                project = data.project,
                                segmentCount = sortedSegments.size,
                                translatedCount = sortedSegments.count { it.translatedText.isNotBlank() },
                                isBusy = isBusy,
                                onUpdateLanguages = viewModel::updateLanguages,
                                onTranscribe = viewModel::startTranscription,
                                onTranslate = { viewModel.startTranslation(it) },
                                modifier = Modifier.weight(1f)
                            )
                            2 -> EditorExportTab(
                                segments = sortedSegments,
                                exportFormat = exportFormat,
                                exportLanguageMode = exportLanguageMode,
                                onSelectFormat = viewModel::setExportFormat,
                                onSelectLanguageMode = viewModel::setExportLanguageMode,
                                onCopy = { text ->
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("subtitles", text))
                                    scope.launch {
                                        snackbarHostState.showSnackbar("クリップボードにコピーしました")
                                    }
                                },
                                onSaveToDevice = {
                                    val ext = if (exportFormat == ExportFormat.SRT) "srt" else "vtt"
                                    val cleanName = data.project.title
                                        .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
                                        .take(40)
                                        .ifBlank { "subtitles" }
                                    createDocumentLauncher.launch("${cleanName}.$ext")
                                },
                                onShare = viewModel::prepareShareExport,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (isWide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        playerSection(
                            Modifier
                                .weight(1.1f)
                                .fillMaxHeight()
                                .padding(16.dp)
                        )
                        editorTabsSection(
                            Modifier
                                .weight(0.9f)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        playerSection(Modifier.fillMaxWidth())
                        editorTabsSection(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                }
            }
        }
    }

    editingSegment?.let { seg ->
        EditSegmentDialog(
            title = stringResource(R.string.editor_subtitle_edit_title),
            initialStartMs = seg.startMs,
            initialEndMs = seg.endMs,
            initialOriginal = seg.originalText,
            initialTranslated = seg.translatedText,
            onSave = { startMs, endMs, orig, trans ->
                viewModel.saveSegmentEdit(seg, startMs, endMs, orig, trans)
            },
            onDismiss = { editingSegment = null }
        )
    }

    if (showAddSegmentDialog) {
        val start = currentPositionMs
        val end = (start + 3000L).coerceAtLeast(start + 1000L)
        EditSegmentDialog(
            title = stringResource(R.string.action_add_segment),
            initialStartMs = start,
            initialEndMs = end,
            initialOriginal = "",
            initialTranslated = "",
            onSave = { sMs, eMs, orig, trans ->
                viewModel.addManualSegment(sMs, eMs, orig, trans)
            },
            onDismiss = { showAddSegmentDialog = false }
        )
    }

    if (showRenameDialog && projectData != null) {
        var titleDraft by remember { mutableStateOf(projectData!!.project.title) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("プロジェクト名を変更") },
            text = {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renameProject(titleDraft)
                        showRenameDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showDeleteProjectDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteProjectDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.editor_delete_project_title)) },
            text = { Text(stringResource(R.string.editor_delete_project_desc)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteProjectDialog = false
                        viewModel.deleteProject()
                    }
                ) {
                    Text(
                        stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteProjectDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun VideoPlayerStage(
    exoPlayer: ExoPlayer?,
    activeSegment: SubtitleSegmentEntity?,
    displayMode: SubtitleDisplayMode,
    showOverlay: Boolean,
    fontSizeSp: Float,
    showBg: Boolean,
    isPlaying: Boolean,
    currentPositionMs: Long,
    totalDurationMs: Long,
    onTogglePlay: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleOverlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.background(MaterialTheme.colorScheme.surface)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(StudioObsidian)
                .clickable(onClick = onTogglePlay)
        ) {
            if (exoPlayer != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { view ->
                        view.player = exoPlayer
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Subtitles,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "ライブ字幕セッション",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(
                        text = "字幕の編集・再翻訳・SRT/VTT書き出しができます",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            if (showOverlay && activeSegment != null) {
                val orig = activeSegment.originalText.trim()
                val trans = activeSegment.translatedText.trim()
                val topLine = when (displayMode) {
                    SubtitleDisplayMode.ORIGINAL -> orig
                    SubtitleDisplayMode.TRANSLATED -> trans.ifBlank { orig }
                    SubtitleDisplayMode.BILINGUAL -> orig
                }
                val bottomLine = if (displayMode == SubtitleDisplayMode.BILINGUAL && trans.isNotBlank() && trans != orig) {
                    trans
                } else {
                    ""
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (showBg) Color.Black.copy(alpha = 0.72f) else Color.Transparent)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (topLine.isNotEmpty()) {
                            Text(
                                text = topLine,
                                color = Color.White,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp + 4f).sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        }
                        if (bottomLine.isNotEmpty()) {
                            Text(
                                text = bottomLine,
                                color = MaterialTheme.colorScheme.secondary,
                                fontSize = (fontSizeSp - 2f).coerceAtLeast(10f).sp,
                                lineHeight = (fontSizeSp + 2f).sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            val safeMax = totalDurationMs.coerceAtLeast(1L).toFloat()
            Slider(
                value = currentPositionMs.coerceIn(0L, totalDurationMs.coerceAtLeast(1L)).toFloat(),
                onValueChange = { onSeekTo(it.toLong()) },
                valueRange = 0f..safeMax,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .testTag("editor_seek_slider")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${SubtitleFormatter.formatCompactTime(currentPositionMs)} / ${SubtitleFormatter.formatCompactTime(totalDurationMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onSeekBy(-5000L) },
                        modifier = Modifier.testTag("player_rewind_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Replay5,
                            contentDescription = stringResource(R.string.cd_rewind),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onTogglePlay)
                            .testTag("player_play_pause_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { onSeekBy(5000L) },
                        modifier = Modifier.testTag("player_forward_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Forward5,
                            contentDescription = stringResource(R.string.cd_forward),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onToggleOverlay,
                    modifier = Modifier.testTag("player_toggle_cc_button")
                ) {
                    Icon(
                        imageVector = if (showOverlay) Icons.Outlined.ClosedCaption else Icons.Outlined.ClosedCaptionDisabled,
                        contentDescription = stringResource(R.string.cd_toggle_subtitles),
                        tint = if (showOverlay) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ProcessingBanner(
    state: ProcessingState,
    onDismissError: () -> Unit,
    onRetry: () -> Unit
) {
    when (state) {
        ProcessingState.Idle -> Unit
        is ProcessingState.ExtractingAudio -> BusyBanner(text = state.message, progress = null)
        is ProcessingState.Transcribing -> BusyBanner(text = state.message, progress = null)
        is ProcessingState.Translating -> {
            val ratio = if (state.total > 0) state.completed.toFloat() / state.total else null
            BusyBanner(
                text = "AIで字幕を翻訳中… (${state.completed}/${state.total})",
                progress = ratio
            )
        }
        is ProcessingState.Error -> {
            ErrorInlineBanner(
                message = state.message,
                onDismiss = onDismissError,
                onRetry = onRetry,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun BusyBanner(text: String, progress: Float?) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun SubtitleListTab(
    segments: List<SubtitleSegmentEntity>,
    activeSegmentId: Long?,
    displayMode: SubtitleDisplayMode,
    searchQuery: String,
    targetLanguageLabel: String,
    isBusy: Boolean,
    onDisplayModeChange: (SubtitleDisplayMode) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onTranscribe: () -> Unit,
    onTranslate: () -> Unit,
    onAddSegment: () -> Unit,
    onSeekToSegment: (SubtitleSegmentEntity) -> Unit,
    onEditSegment: (SubtitleSegmentEntity) -> Unit,
    onDeleteSegment: (SubtitleSegmentEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val filtered = remember(segments, searchQuery) {
        if (searchQuery.isBlank()) {
            segments
        } else {
            segments.filter {
                it.originalText.contains(searchQuery, ignoreCase = true) ||
                    it.translatedText.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    LaunchedEffect(activeSegmentId) {
        if (activeSegmentId != null && searchQuery.isBlank()) {
            val idx = filtered.indexOfFirst { it.id == activeSegmentId }
            if (idx >= 0) {
                listState.animateScrollToItem(idx)
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onTranscribe,
                enabled = !isBusy,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("transcribe_button")
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (segments.isEmpty()) "自動字幕生成" else "再文字起こし",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = onTranslate,
                enabled = !isBusy && segments.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("translate_button")
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "${targetLanguageLabel}翻訳",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (segments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    SubtitleDisplayMode.BILINGUAL to stringResource(R.string.editor_display_mode_bilingual),
                    SubtitleDisplayMode.ORIGINAL to stringResource(R.string.editor_display_mode_original),
                    SubtitleDisplayMode.TRANSLATED to stringResource(R.string.editor_display_mode_translated)
                ).forEach { (mode, label) ->
                    FilterChip(
                        selected = displayMode == mode,
                        onClick = { onDisplayModeChange(mode) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("display_mode_${mode.name.lowercase()}")
                    )
                }
                OutlinedButton(
                    onClick = onAddSegment,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("add_segment_button")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_add_segment))
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.editor_search_placeholder)) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_clear_search))
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("subtitle_search_input")
            )
        }

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Subtitles,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(42.dp)
                    )
                    Text(
                        text = if (segments.isEmpty()) {
                            stringResource(R.string.editor_no_subtitles_title)
                        } else {
                            "検索結果がありません"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    if (segments.isEmpty()) {
                        Text(
                            text = stringResource(R.string.editor_no_subtitles_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        OutlinedButton(
                            onClick = onAddSegment,
                            modifier = Modifier.testTag("empty_add_segment_btn")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("手動で字幕を追加")
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.id }) { segment ->
                    SubtitleSegmentCard(
                        segment = segment,
                        isActive = segment.id == activeSegmentId,
                        displayMode = displayMode,
                        onClick = { onSeekToSegment(segment) },
                        onEdit = { onEditSegment(segment) },
                        onDelete = { onDeleteSegment(segment) }
                    )
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun SubtitleSegmentCard(
    segment: SubtitleSegmentEntity,
    isActive: Boolean,
    displayMode: SubtitleDisplayMode,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val borderColor = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("segment_card_${segment.id}"),
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(if (isActive) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Surface(
                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "${SubtitleFormatter.formatPreciseTime(segment.startMs, '.')} → ${SubtitleFormatter.formatPreciseTime(segment.endMs, '.')}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                AnimatedVisibility(
                    visible = displayMode != SubtitleDisplayMode.TRANSLATED || segment.translatedText.isBlank()
                ) {
                    Text(
                        text = segment.originalText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (segment.translatedText.isNotBlank() && displayMode != SubtitleDisplayMode.ORIGINAL) {
                    Text(
                        text = segment.translatedText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            Column {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("edit_segment_btn_${segment.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.cd_edit_segment),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_segment_btn_${segment.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = stringResource(R.string.cd_delete_segment),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
