package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.SubtitleFormatter
import com.example.data.model.SupportedLanguages
import com.example.live.LiveAiEngine
import com.example.live.LiveCaptionState
import com.example.live.LiveCaptureMode
import com.example.live.LivePlatformPreset
import com.example.live.LiveTranscriptEntry
import com.example.live.livePlatformPresets
import com.example.ui.components.ErrorInlineBanner
import com.example.ui.components.LanguagePickerDialog
import com.example.ui.components.LanguageSelectorChip
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.liquidGlass
import com.example.ui.theme.StudioSuccess

@Composable
fun LiveCaptionScreen(
    liveState: LiveCaptionState,
    subtitleFontSizeSp: Float,
    hasOverlayPermission: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onToggleOverlayEnabled: (Boolean) -> Unit,
    onToggleOverlayVisible: () -> Unit,
    onSelectAiEngine: (LiveAiEngine) -> Unit,
    onSelectCaptureMode: (LiveCaptureMode) -> Unit,
    onToggleTranscriptionOnly: (Boolean) -> Unit,
    onSelectSourceLanguage: (String) -> Unit,
    onSelectTargetLanguage: (String) -> Unit,
    onStartCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onOpenBrowser: (name: String, url: String) -> Unit,
    onSaveSession: (title: String) -> Unit,
    onClearHistory: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSourcePicker by remember { mutableStateOf(false) }
    var showTargetPicker by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var saveTitleInput by remember { mutableStateOf("ライブ字幕セッション") }
    var customUrlInput by remember { mutableStateOf("") }

    val reversedEntries = remember(liveState.entries) { liveState.entries.asReversed() }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 108.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.live_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LiquidGlassPill(
                            tint = if (liveState.isRunning) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            containerAlpha = 0.16f,
                            borderAlpha = 0.45f
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (liveState.isRunning) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.primary
                                        )
                                )
                                Text(
                                    text = if (liveState.isRunning) "LIVE" else "GEMINI",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (liveState.isRunning) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.live_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Live Subtitle Board (ideal for Android Split-Screen mode)
            item {
                LiveSubtitleBoard(
                    liveState = liveState,
                    subtitleFontSizeSp = subtitleFontSizeSp
                )
            }

            // Error Banner
            if (!liveState.errorMessage.isNullOrBlank()) {
                item {
                    ErrorInlineBanner(
                        message = liveState.errorMessage,
                        onDismiss = onDismissError
                    )
                }
            }

            // Silence tip for DRM-protected or opted-out apps
            if (liveState.isRunning && liveState.consecutiveSilentChunks >= 3) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.live_silence_tip),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // System-wide Floating Caption Overlay Card (Android Live Caption style)
            item {
                LiquidGlassCard(
                    accentColor = MaterialTheme.colorScheme.primary,
                    selected = hasOverlayPermission && liveState.overlayEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Layers,
                                contentDescription = null,
                                tint = if (hasOverlayPermission) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.live_overlay_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Surface(
                                        color = if (hasOverlayPermission) {
                                            StudioSuccess.copy(alpha = 0.16f)
                                        } else {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        },
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            if (hasOverlayPermission) {
                                                Icon(
                                                    imageVector = Icons.Rounded.CheckCircle,
                                                    contentDescription = null,
                                                    tint = StudioSuccess,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            }
                                            Text(
                                                text = stringResource(
                                                    if (hasOverlayPermission) R.string.live_overlay_granted
                                                    else R.string.live_overlay_denied
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (hasOverlayPermission) StudioSuccess
                                                else MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.live_overlay_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (hasOverlayPermission) {
                                Switch(
                                    checked = liveState.overlayEnabled,
                                    onCheckedChange = onToggleOverlayEnabled,
                                    modifier = Modifier.testTag("live_overlay_enabled_switch")
                                )
                            }
                        }

                        if (!hasOverlayPermission) {
                            OutlinedButton(
                                onClick = onRequestOverlayPermission,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("live_request_overlay_permission_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Layers,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.live_overlay_permission_btn))
                            }
                        } else if (liveState.isRunning) {
                            OutlinedButton(
                                onClick = onToggleOverlayVisible,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("live_toggle_overlay_visible_btn")
                            ) {
                                Icon(
                                    imageVector = if (liveState.overlayVisible) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    stringResource(
                                        if (liveState.overlayVisible) R.string.live_overlay_hide_btn
                                        else R.string.live_overlay_show_btn
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // AI Engine Selection (On-Device / Hybrid / Cloud Gemini)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.live_engine_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiEngineOptionCard(
                            title = stringResource(R.string.live_engine_on_device),
                            description = stringResource(R.string.live_engine_on_device_desc),
                            badge = "OFFLINE",
                            icon = Icons.Outlined.Memory,
                            selected = liveState.aiEngine == LiveAiEngine.ON_DEVICE,
                            enabled = !liveState.isRunning,
                            onClick = { onSelectAiEngine(LiveAiEngine.ON_DEVICE) },
                            testTag = "live_engine_on_device"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AiEngineOptionCard(
                                title = stringResource(R.string.live_engine_hybrid),
                                description = stringResource(R.string.live_engine_hybrid_desc),
                                badge = "HYBRID",
                                icon = Icons.Rounded.AutoAwesome,
                                selected = liveState.aiEngine == LiveAiEngine.HYBRID,
                                enabled = !liveState.isRunning,
                                onClick = { onSelectAiEngine(LiveAiEngine.HYBRID) },
                                testTag = "live_engine_hybrid",
                                modifier = Modifier.weight(1f)
                            )
                            AiEngineOptionCard(
                                title = stringResource(R.string.live_engine_cloud),
                                description = stringResource(R.string.live_engine_cloud_desc),
                                badge = "GEMINI",
                                icon = Icons.Rounded.CloudQueue,
                                selected = liveState.aiEngine == LiveAiEngine.CLOUD_GEMINI,
                                enabled = !liveState.isRunning,
                                onClick = { onSelectAiEngine(LiveAiEngine.CLOUD_GEMINI) },
                                testTag = "live_engine_cloud",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Capture Mode Selection
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "音声取得モード",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CaptureModeCard(
                            title = stringResource(R.string.live_mode_internal),
                            description = if (liveState.aiEngine == LiveAiEngine.ON_DEVICE) {
                                "内部音声をオンデバイスAIへ送信（Android 13+）"
                            } else {
                                stringResource(R.string.live_mode_internal_desc)
                            },
                            icon = Icons.Rounded.Headphones,
                            selected = liveState.captureMode == LiveCaptureMode.INTERNAL_AUDIO,
                            enabled = !liveState.isRunning,
                            onClick = { onSelectCaptureMode(LiveCaptureMode.INTERNAL_AUDIO) },
                            testTag = "live_mode_internal",
                            modifier = Modifier.weight(1f)
                        )
                        CaptureModeCard(
                            title = stringResource(R.string.live_mode_mic),
                            description = stringResource(R.string.live_mode_mic_desc),
                            icon = Icons.Rounded.Mic,
                            selected = liveState.captureMode == LiveCaptureMode.MICROPHONE,
                            enabled = !liveState.isRunning,
                            onClick = { onSelectCaptureMode(LiveCaptureMode.MICROPHONE) },
                            testTag = "live_mode_mic",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (liveState.aiEngine == LiveAiEngine.ON_DEVICE && liveState.sourceLanguage == "auto") {
                        Text(
                            text = "※ オンデバイスAIでは「元の言語」に動画の言語（英語・韓国語など）を指定すると認識精度が向上します。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            // Transcription Mode (Bilingual vs Transcription-Only) + Language Selectors
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        androidx.compose.material3.FilterChip(
                            selected = !liveState.transcriptionOnly,
                            onClick = { onToggleTranscriptionOnly(false) },
                            colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                                containerColor = Color.White.copy(alpha = 0.06f),
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                            ),
                            label = {
                                Text(
                                    text = stringResource(R.string.live_mode_bilingual),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("live_mode_bilingual_chip")
                        )
                        androidx.compose.material3.FilterChip(
                            selected = liveState.transcriptionOnly,
                            onClick = { onToggleTranscriptionOnly(true) },
                            colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                                containerColor = Color.White.copy(alpha = 0.06f),
                                selectedContainerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f)
                            ),
                            label = {
                                Text(
                                    text = stringResource(R.string.live_mode_transcript_only),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("live_mode_transcript_only_chip")
                        )
                    }

                    if (liveState.transcriptionOnly) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LanguageSelectorChip(
                                label = stringResource(R.string.live_transcript_only_lang_label),
                                selectedValue = SupportedLanguages.sourceLabel(liveState.sourceLanguage),
                                onClick = { showSourcePicker = true },
                                accentColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("live_source_lang_chip")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    "ja" to "日本語のみ",
                                    "en" to "英語のみ",
                                    "ko" to "韓国語のみ",
                                    SupportedLanguages.AUTO_CODE to "自動検出"
                                ).forEach { (code, label) ->
                                    val selected = liveState.sourceLanguage == code
                                    androidx.compose.material3.FilterChip(
                                        selected = selected,
                                        onClick = { onSelectSourceLanguage(code) },
                                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                                            containerColor = Color.White.copy(alpha = 0.05f),
                                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.26f)
                                        ),
                                        label = {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("live_quick_lang_$code")
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LanguageSelectorChip(
                                label = stringResource(R.string.label_source_language),
                                selectedValue = SupportedLanguages.sourceLabel(liveState.sourceLanguage),
                                onClick = { showSourcePicker = true },
                                accentColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("live_source_lang_chip")
                            )
                            LanguageSelectorChip(
                                label = stringResource(R.string.label_target_language),
                                selectedValue = SupportedLanguages.targetLabel(liveState.targetLanguage),
                                onClick = { showTargetPicker = true },
                                accentColor = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("live_target_lang_chip")
                            )
                        }
                    }
                }
            }

            // Primary Start / Stop CTA
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("live_start_stop_button")
                    ) {
                        Icon(
                            imageVector = if (liveState.isRunning) {
                                Icons.Rounded.Stop
                            } else {
                                Icons.Rounded.PlayArrow
                            },
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (liveState.isRunning) {
                                "${stringResource(R.string.live_action_stop)}（${SubtitleFormatter.formatCompactTime(liveState.elapsedMs)}）"
                            } else {
                                stringResource(R.string.live_action_start)
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                    }

                    if (liveState.isRunning) {
                        LinearProgressIndicator(
                            progress = { liveState.audioLevel.coerceIn(0.04f, 1f) },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "APIキー不要（Firebase AI Logic / Gemini）• 通知バー・分割画面でも字幕表示",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // In-app Video Platform Presets + Custom URL
            item {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.live_platforms_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.live_platforms_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        val chunked = livePlatformPresets.chunked(2)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            chunked.forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowItems.forEach { preset ->
                                        PlatformPresetCard(
                                            preset = preset,
                                            onClick = { onOpenBrowser(preset.name, preset.url) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (rowItems.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = customUrlInput,
                                onValueChange = { customUrlInput = it },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.live_url_placeholder),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Language,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("live_custom_url_input")
                            )
                            Button(
                                onClick = {
                                    val url = customUrlInput.trim()
                                    if (url.isNotEmpty()) {
                                        onOpenBrowser("カスタムURL", url)
                                    }
                                },
                                enabled = customUrlInput.isNotBlank(),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("live_open_url_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.live_action_open_url),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }

            // Transcript Log Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "字幕ログ（${liveState.entries.size}行）",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(
                            onClick = onClearHistory,
                            enabled = liveState.entries.isNotEmpty(),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("live_clear_history_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteSweep,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.live_action_clear))
                        }
                        OutlinedButton(
                            onClick = {
                                saveTitleInput = "ライブ字幕 ${SubtitleFormatter.formatCompactTime(liveState.elapsedMs)}"
                                showSaveDialog = true
                            },
                            enabled = liveState.entries.isNotEmpty(),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("live_save_library_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Save,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.live_action_save_library),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }

            if (reversedEntries.isEmpty()) {
                item {
                    LiquidGlassCard(
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "ここにリアルタイムの原文と翻訳ログが追加されます",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(reversedEntries, key = { it.id }) { entry ->
                    LiveLogEntryCard(entry = entry)
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    if (showSourcePicker) {
        LanguagePickerDialog(
            title = stringResource(R.string.label_source_language),
            options = SupportedLanguages.sourceLanguages,
            selectedCode = liveState.sourceLanguage,
            onSelect = onSelectSourceLanguage,
            onDismiss = { showSourcePicker = false }
        )
    }

    if (showTargetPicker) {
        LanguagePickerDialog(
            title = stringResource(R.string.label_target_language),
            options = SupportedLanguages.targetLanguages,
            selectedCode = liveState.targetLanguage,
            onSelect = onSelectTargetLanguage,
            onDismiss = { showTargetPicker = false }
        )
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.live_action_save_library)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "字幕ログをライブラリに保存すると、あとから編集・再翻訳・SRT/VTT書き出しができます。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = saveTitleInput,
                        onValueChange = { saveTitleInput = it },
                        label = { Text("タイトル") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("live_save_title_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSaveDialog = false
                        onSaveSession(saveTitleInput.trim().ifBlank { "ライブ字幕セッション" })
                    },
                    modifier = Modifier.testTag("live_save_confirm_button")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun LiveSubtitleBoard(
    liveState: LiveCaptionState,
    subtitleFontSizeSp: Float
) {
    LiquidGlassCard(
        shape = RoundedCornerShape(24.dp),
        accentColor = MaterialTheme.colorScheme.primary,
        selected = liveState.isRunning,
        strong = true,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 132.dp)
            .testTag("live_subtitle_board")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            val orig = liveState.partialOriginal.ifBlank { liveState.latestOriginal }.trim()
            val isPartial = liveState.partialOriginal.isNotBlank()
            val trans = liveState.latestTranslated.trim()
            if (orig.isNotBlank() || trans.isNotBlank()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (orig.isNotBlank()) {
                        Text(
                            text = orig,
                            color = if (isPartial) Color.White.copy(alpha = 0.78f) else Color.White,
                            fontSize = (if (liveState.transcriptionOnly) subtitleFontSizeSp else subtitleFontSizeSp * 0.92f)
                                .coerceIn(13f, 24f).sp,
                            fontWeight = if (liveState.transcriptionOnly && !isPartial) FontWeight.SemiBold else FontWeight.Normal,
                            lineHeight = (subtitleFontSizeSp * 1.25f).coerceIn(18f, 30f).sp,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (!liveState.transcriptionOnly && trans.isNotBlank() && trans != orig) {
                        Text(
                            text = trans,
                            color = MaterialTheme.colorScheme.secondary,
                            fontSize = subtitleFontSizeSp.coerceIn(15f, 26f).sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = (subtitleFontSizeSp * 1.3f).coerceIn(20f, 34f).sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = if (liveState.isRunning) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = if (liveState.isRunning) {
                            liveState.statusMessage.ifBlank { stringResource(R.string.live_waiting_audio) }
                        } else {
                            "開始ボタンを押すとここに\nリアルタイム字幕・翻訳が表示されます"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun CaptureModeCard(
    title: String,
    description: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    LiquidGlassCard(
        shape = RoundedCornerShape(18.dp),
        accentColor = MaterialTheme.colorScheme.primary,
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 84.dp)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlatformPresetCard(
    preset: LivePlatformPreset,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassCard(
        shape = RoundedCornerShape(16.dp),
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 56.dp)
            .testTag("live_platform_${preset.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tv,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = preset.badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun LiveLogEntryCard(entry: LiveTranscriptEntry) {
    LiquidGlassCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_log_entry_${entry.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${SubtitleFormatter.formatCompactTime(entry.startMs)} – ${SubtitleFormatter.formatCompactTime(entry.endMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (entry.detectedLanguage.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = entry.detectedLanguage.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Text(
                text = entry.originalText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (entry.translatedText.isNotBlank() && entry.translatedText != entry.originalText) {
                Text(
                    text = entry.translatedText,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

@Composable
private fun AiEngineOptionCard(
    title: String,
    description: String,
    badge: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    LiquidGlassCard(
        shape = RoundedCornerShape(18.dp),
        accentColor = MaterialTheme.colorScheme.primary,
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
