package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.SubtitlesOff
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.R
import com.example.data.model.SubtitleFormatter
import com.example.live.LiveCaptionState
import com.example.ui.components.liquidGlass
import com.example.ui.theme.GlassBarFill
import com.example.ui.theme.StudioObsidian

internal fun sanitizeWebUrl(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "https://m.youtube.com/"
    val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        trimmed
    } else {
        "https://$trimmed"
    }
    return try {
        val uri = android.net.Uri.parse(withScheme)
        val scheme = uri.scheme?.lowercase()
        if ((scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()) {
            withScheme
        } else {
            "https://m.youtube.com/"
        }
    } catch (_: Exception) {
        "https://m.youtube.com/"
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LiveBrowserOverlay(
    initialUrl: String,
    platformName: String,
    liveState: LiveCaptionState,
    subtitleFontSizeSp: Float,
    onStartCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val safeInitialUrl = remember(initialUrl) { sanitizeWebUrl(initialUrl) }

    var pageTitle by remember { mutableStateOf(platformName.ifBlank { "動画プレイヤー" }) }
    var isLoading by remember { mutableStateOf(true) }
    var canGoBack by remember { mutableStateOf(false) }
    var showCaptionOverlay by remember { mutableStateOf(true) }
    var alignCaptionTop by remember { mutableStateOf(false) }

    val webView = remember {
        WebView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = true
                displayZoomControls = false
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        pageTitle = title
                    }
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val scheme = request?.url?.scheme?.lowercase()
                    return scheme != "https" && scheme != "http"
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    isLoading = true
                    canGoBack = view?.canGoBack() == true
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    isLoading = false
                    canGoBack = view?.canGoBack() == true
                }
            }
            loadUrl(safeInitialUrl)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView.stopLoading()
            webView.destroy()
        }
    }

    BackHandler {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            onClose()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // Top Browser Toolbar
        Surface(
            color = GlassBarFill,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (webView.canGoBack()) webView.goBack() else onClose()
                    },
                    modifier = Modifier.testTag("browser_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_browser_back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (liveState.isRunning) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.outline
                                )
                        )
                        Text(
                            text = pageTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (liveState.isRunning) {
                            "${liveState.captureMode.label} • ${SubtitleFormatter.formatCompactTime(liveState.elapsedMs)}"
                        } else {
                            platformName.ifBlank { safeInitialUrl }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (liveState.isRunning) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { alignCaptionTop = !alignCaptionTop },
                    modifier = Modifier.testTag("browser_move_caption_button")
                ) {
                    Icon(
                        imageVector = if (alignCaptionTop) {
                            Icons.Rounded.VerticalAlignBottom
                        } else {
                            Icons.Rounded.VerticalAlignTop
                        },
                        contentDescription = if (alignCaptionTop) "字幕を下へ移動" else "字幕を上へ移動",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = { showCaptionOverlay = !showCaptionOverlay },
                    modifier = Modifier.testTag("browser_toggle_cc_button")
                ) {
                    Icon(
                        imageVector = if (showCaptionOverlay) {
                            Icons.Outlined.Subtitles
                        } else {
                            Icons.Outlined.SubtitlesOff
                        },
                        contentDescription = stringResource(R.string.cd_toggle_subtitles),
                        tint = if (showCaptionOverlay) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = { webView.reload() },
                    modifier = Modifier.testTag("browser_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.cd_browser_refresh),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("browser_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_browser_close),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        }

        // WebView + Floating Bilingual Caption Overlay
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize()
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = showCaptionOverlay && (
                    liveState.isRunning ||
                        liveState.latestOriginal.isNotBlank() ||
                        liveState.latestTranslated.isNotBlank()
                    ),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(if (alignCaptionTop) Alignment.TopCenter else Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(
                            shape = RoundedCornerShape(22.dp),
                            accentColor = MaterialTheme.colorScheme.primary,
                            selected = liveState.isRunning,
                            strong = true
                        )
                ) {
                    val captionEntries = remember(liveState.entries) {
                        liveState.entries.takeLast(60)
                    }
                    val partial = liveState.partialOriginal.trim()
                    val listState = rememberLazyListState()
                    val totalItems = captionEntries.size + if (partial.isNotBlank()) 1 else 0

                    androidx.compose.runtime.LaunchedEffect(totalItems, partial) {
                        if (totalItems > 0 && !listState.isScrollInProgress) {
                            listState.animateScrollToItem(totalItems - 1)
                        }
                    }

                    if (captionEntries.isEmpty() && partial.isBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = liveState.statusMessage.ifBlank {
                                    stringResource(R.string.live_waiting_audio)
                                },
                                color = Color.White.copy(alpha = 0.88f),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 160.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("browser_caption_scroll_list"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(
                                items = captionEntries,
                                key = { _, item -> item.id }
                            ) { idx, entry ->
                                val isLatest = idx == captionEntries.lastIndex && partial.isBlank()
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (entry.originalText.isNotBlank()) {
                                        Text(
                                            text = entry.originalText.trim(),
                                            color = if (isLatest) Color.White else Color.White.copy(alpha = 0.70f),
                                            fontSize = (if (liveState.transcriptionOnly && isLatest) subtitleFontSizeSp else subtitleFontSizeSp * 0.88f)
                                                .coerceIn(12f, 22f).sp,
                                            fontWeight = if (liveState.transcriptionOnly && isLatest) FontWeight.SemiBold else FontWeight.Normal,
                                            lineHeight = (subtitleFontSizeSp * 1.2f).coerceIn(16f, 28f).sp,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    if (!liveState.transcriptionOnly &&
                                        entry.translatedText.isNotBlank() &&
                                        entry.translatedText.trim() != entry.originalText.trim()
                                    ) {
                                        Text(
                                            text = entry.translatedText.trim(),
                                            color = if (isLatest) MaterialTheme.colorScheme.secondary
                                            else MaterialTheme.colorScheme.secondary.copy(alpha = 0.72f),
                                            fontSize = (if (isLatest) subtitleFontSizeSp else subtitleFontSizeSp * 0.90f)
                                                .coerceIn(12f, 24f).sp,
                                            fontWeight = if (isLatest) FontWeight.SemiBold else FontWeight.Normal,
                                            lineHeight = (subtitleFontSizeSp * 1.25f).coerceIn(18f, 30f).sp,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    if (idx < captionEntries.lastIndex || partial.isNotBlank()) {
                                        HorizontalDivider(
                                            color = Color.White.copy(alpha = 0.10f),
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                }
                            }
                            if (partial.isNotBlank()) {
                                item(key = "live_partial_row") {
                                    Text(
                                        text = partial,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.90f),
                                        fontSize = subtitleFontSizeSp.coerceIn(13f, 24f).sp,
                                        lineHeight = (subtitleFontSizeSp * 1.25f).coerceIn(18f, 30f).sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Live Caption Control Bar
        Surface(
            color = GlassBarFill,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (liveState.isRunning) {
                    LinearProgressIndicator(
                        progress = { liveState.audioLevel.coerceIn(0.05f, 1f) },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                liveState.errorMessage != null -> liveState.errorMessage
                                liveState.isRunning && liveState.consecutiveSilentChunks >= 3 ->
                                    stringResource(R.string.live_silence_tip)
                                liveState.isRunning ->
                                    liveState.statusMessage.ifBlank {
                                        stringResource(R.string.live_waiting_audio)
                                    }
                                else -> "動画を再生して「開始」を押してください"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (liveState.errorMessage != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = if (liveState.isRunning) onStopCapture else onStartCapture,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (liveState.isRunning) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            contentColor = if (liveState.isRunning) {
                                MaterialTheme.colorScheme.onError
                            } else {
                                MaterialTheme.colorScheme.onPrimary
                            }
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("browser_live_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (liveState.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (liveState.isRunning) {
                                stringResource(R.string.live_action_stop)
                            } else {
                                "字幕開始"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}
