package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.UserPreferences
import com.example.data.model.SupportedLanguages
import com.example.data.remote.OnDeviceTranslationService
import com.example.live.OnDeviceSpeechEngine
import com.example.live.SpeechPackStatus
import com.example.ui.components.LanguagePickerDialog
import com.example.ui.components.LanguageSelectorChip
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.WhisperKeyStatusBanner
import com.example.ui.theme.StudioSuccess
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    downloadedModels: Set<String>,
    downloadingModels: Set<String>,
    speechPackStatuses: Map<String, SpeechPackStatus>,
    downloadingSpeechPacks: Set<String>,
    speechPackProgress: Map<String, Int>,
    onRefreshPacks: () -> Unit,
    onDownloadSpeechPack: (String) -> Unit,
    onToggleUseOnDeviceTranslation: (Boolean) -> Unit,
    onToggleTranscriptionOnly: (Boolean) -> Unit,
    onDownloadModel: (String) -> Unit,
    onDeleteModel: (String) -> Unit,
    onSelectDefaultSource: (String) -> Unit,
    onSelectDefaultTarget: (String) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onShowBackgroundChange: (Boolean) -> Unit,
    onWhisperPromptHintChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showSourcePicker by remember { mutableStateOf(false) }
    var showTargetPicker by remember { mutableStateOf(false) }
    var promptDraft by remember(preferences.whisperPromptHint) {
        mutableStateOf(preferences.whisperPromptHint)
    }

    val openVoiceInputSettings: () -> Unit = {
        val candidates = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent("com.android.settings.TTS_SETTINGS"),
            Intent(Settings.ACTION_LOCALE_SETTINGS)
        )
        for (intent in candidates) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                break
            } catch (_: Exception) {
            }
        }
    }

    val managedLanguages = remember {
        OnDeviceTranslationService.popularLanguageCodes.take(7)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 16.dp,
                bottom = 112.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.nav_settings),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    LiquidGlassPill(
                        tint = MaterialTheme.colorScheme.primary,
                        containerAlpha = 0.14f,
                        borderAlpha = 0.35f
                    ) {
                        Text(
                            text = "LIQUID GLASS",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.label_whisper_status_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    WhisperKeyStatusBanner(isConfigured = true)
                }
            }

            // ML Kit On-Device Translation Pack Management
            item {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Memory,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.settings_on_device_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = onRefreshPacks,
                                modifier = Modifier.testTag("settings_refresh_packs_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = stringResource(R.string.model_refresh),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.settings_on_device_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Text(
                            text = stringResource(R.string.settings_translation_engine_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = !preferences.useOnDeviceTranslation,
                                onClick = { onToggleUseOnDeviceTranslation(false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = Color.White.copy(alpha = 0.06f),
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                                ),
                                label = {
                                    Text(
                                        text = stringResource(R.string.settings_engine_cloud),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                modifier = Modifier.testTag("settings_engine_cloud_chip")
                            )
                            FilterChip(
                                selected = preferences.useOnDeviceTranslation,
                                onClick = { onToggleUseOnDeviceTranslation(true) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = Color.White.copy(alpha = 0.06f),
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                                ),
                                label = {
                                    Text(
                                        text = stringResource(R.string.settings_engine_on_device),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                modifier = Modifier.testTag("settings_engine_on_device_chip")
                            )
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            managedLanguages.forEach { code ->
                                val normalized = OnDeviceTranslationService.normalizeToAppCode(code)
                                val isDownloaded = normalized in downloadedModels || code in downloadedModels ||
                                    (code == "zh-Hans" && "zh" in downloadedModels)
                                val isDownloading = code in downloadingModels
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = SupportedLanguages.targetLabel(code),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (isDownloaded) {
                                                Icon(
                                                    imageVector = Icons.Rounded.CheckCircle,
                                                    contentDescription = null,
                                                    tint = StudioSuccess,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                            Text(
                                                text = if (isDownloaded) {
                                                    stringResource(R.string.model_downloaded)
                                                } else {
                                                    stringResource(R.string.model_not_downloaded)
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isDownloaded) StudioSuccess
                                                else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    when {
                                        isDownloading -> {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.padding(horizontal = 8.dp)
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp
                                                )
                                                Text(
                                                    text = stringResource(R.string.model_downloading),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        isDownloaded -> {
                                            IconButton(
                                                onClick = { onDeleteModel(code) },
                                                modifier = Modifier.testTag("delete_model_$code")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = stringResource(R.string.model_delete),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        else -> {
                                            TextButton(
                                                onClick = { onDownloadModel(code) },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("download_model_$code")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.CloudDownload,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.size(4.dp))
                                                Text(
                                                    text = stringResource(R.string.model_download),
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Android OS On-Device Speech Recognition Pack Management (separate from ML Kit!)
            item {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = MaterialTheme.colorScheme.secondary
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RecordVoiceOver,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.settings_speech_pack_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_speech_pack_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            managedLanguages.forEach { code ->
                                val status = speechPackStatuses[code] ?: SpeechPackStatus.UNKNOWN
                                val isDownloading = code in downloadingSpeechPacks
                                val progress = speechPackProgress[code]
                                val bcp47 = OnDeviceSpeechEngine.toBcp47LanguageTag(code)

                                val (statusLabel, statusColor) = when (status) {
                                    SpeechPackStatus.INSTALLED ->
                                        stringResource(R.string.speech_pack_installed) to StudioSuccess
                                    SpeechPackStatus.PENDING ->
                                        stringResource(R.string.speech_pack_pending) to MaterialTheme.colorScheme.secondary
                                    SpeechPackStatus.DOWNLOADABLE ->
                                        stringResource(R.string.speech_pack_downloadable) to MaterialTheme.colorScheme.onSurfaceVariant
                                    SpeechPackStatus.UNSUPPORTED ->
                                        stringResource(R.string.speech_pack_unsupported) to MaterialTheme.colorScheme.error
                                    SpeechPackStatus.UNKNOWN ->
                                        stringResource(R.string.speech_pack_unknown) to MaterialTheme.colorScheme.onSurfaceVariant
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${SupportedLanguages.targetLabel(code)}（$bcp47）",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (status == SpeechPackStatus.INSTALLED) {
                                                Icon(
                                                    imageVector = Icons.Rounded.CheckCircle,
                                                    contentDescription = null,
                                                    tint = StudioSuccess,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            } else if (status == SpeechPackStatus.PENDING) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Schedule,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                            Text(
                                                text = statusLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = statusColor
                                            )
                                        }
                                    }

                                    when {
                                        isDownloading -> {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.padding(horizontal = 8.dp)
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                    color = MaterialTheme.colorScheme.secondary
                                                )
                                                Text(
                                                    text = if (progress != null && progress > 0) "$progress%" else stringResource(R.string.model_downloading),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.secondary
                                                )
                                            }
                                        }
                                        status == SpeechPackStatus.INSTALLED -> {
                                            LiquidGlassPill(
                                                tint = StudioSuccess,
                                                containerAlpha = 0.14f,
                                                borderAlpha = 0.4f
                                            ) {
                                                Text(
                                                    text = "OK",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    color = StudioSuccess,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        status == SpeechPackStatus.DOWNLOADABLE || status == SpeechPackStatus.PENDING || status == SpeechPackStatus.UNKNOWN -> {
                                            TextButton(
                                                onClick = { onDownloadSpeechPack(code) },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("download_speech_pack_$code")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.CloudDownload,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.size(4.dp))
                                                Text(
                                                    text = stringResource(R.string.model_download),
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = MaterialTheme.colorScheme.secondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = openVoiceInputSettings,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("open_voice_settings_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(R.string.speech_pack_open_settings))
                        }
                    }
                }
            }

            item {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_defaults_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = stringResource(R.string.settings_transcription_only_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.settings_transcription_only_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = preferences.transcriptionOnly,
                                onCheckedChange = onToggleTranscriptionOnly,
                                modifier = Modifier.testTag("settings_transcription_only_switch")
                            )
                        }
                        if (preferences.transcriptionOnly) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    "ja" to "日本語のみ",
                                    "en" to "英語のみ",
                                    "ko" to "韓国語のみ",
                                    SupportedLanguages.AUTO_CODE to "自動"
                                ).forEach { (code, label) ->
                                    FilterChip(
                                        selected = preferences.defaultSourceLanguage == code,
                                        onClick = { onSelectDefaultSource(code) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = Color.White.copy(alpha = 0.06f),
                                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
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
                                            .testTag("settings_quick_source_$code")
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LanguageSelectorChip(
                                label = if (preferences.transcriptionOnly) {
                                    stringResource(R.string.live_transcript_only_lang_label)
                                } else {
                                    stringResource(R.string.label_source_language)
                                },
                                selectedValue = SupportedLanguages.sourceLabel(preferences.defaultSourceLanguage),
                                onClick = { showSourcePicker = true },
                                accentColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_source_lang_chip")
                            )
                            if (!preferences.transcriptionOnly) {
                                LanguageSelectorChip(
                                    label = stringResource(R.string.label_target_language),
                                    selectedValue = SupportedLanguages.targetLabel(preferences.defaultTargetLanguage),
                                    onClick = { showTargetPicker = true },
                                    accentColor = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_target_lang_chip")
                                )
                            }
                        }
                        OutlinedTextField(
                            value = promptDraft,
                            onValueChange = {
                                promptDraft = it
                                onWhisperPromptHintChange(it)
                            },
                            label = { Text(stringResource(R.string.settings_whisper_prompt_hint)) },
                            placeholder = { Text("例: 字幕ラボ, Gemini, Next.js") },
                            maxLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_whisper_prompt_input")
                        )
                    }
                }
            }

            item {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_display_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        // Live Subtitle Overlay Preview
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(104.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            Color(0xFF0D182A),
                                            Color(0xFF0B2A2D),
                                            Color(0xFF21180E)
                                        )
                                    )
                                )
                                .padding(12.dp),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (preferences.showSubtitleBackground) {
                                            Color.Black.copy(alpha = 0.68f)
                                        } else {
                                            Color.Transparent
                                        }
                                    )
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "これは字幕プレビューのサンプルです",
                                    color = Color.White,
                                    fontSize = preferences.subtitleFontSizeSp.sp,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "This is a live subtitle preview",
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontSize = (preferences.subtitleFontSizeSp - 2f).coerceAtLeast(10f).sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.settings_font_size),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "${preferences.subtitleFontSizeSp.roundToInt()} sp",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = preferences.subtitleFontSizeSp,
                            onValueChange = onFontSizeChange,
                            valueRange = 11f..22f,
                            steps = 10,
                            modifier = Modifier.testTag("settings_font_size_slider")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.settings_show_bg),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = preferences.showSubtitleBackground,
                                onCheckedChange = onShowBackgroundChange,
                                modifier = Modifier.testTag("settings_show_bg_switch")
                            )
                        }
                    }
                }
            }

            item {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_about_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        InfoRow(
                            icon = Icons.Outlined.Mic,
                            text = stringResource(R.string.settings_about_transcription),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                        InfoRow(
                            icon = Icons.Outlined.AutoAwesome,
                            text = stringResource(R.string.settings_about_translation),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                        InfoRow(
                            icon = Icons.Outlined.Shield,
                            text = stringResource(R.string.settings_about_privacy),
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }
        }
    }

    if (showSourcePicker) {
        LanguagePickerDialog(
            title = stringResource(R.string.label_source_language),
            options = SupportedLanguages.sourceLanguages,
            selectedCode = preferences.defaultSourceLanguage,
            onSelect = onSelectDefaultSource,
            onDismiss = { showSourcePicker = false }
        )
    }

    if (showTargetPicker) {
        LanguagePickerDialog(
            title = stringResource(R.string.label_target_language),
            options = SupportedLanguages.targetLanguages,
            selectedCode = preferences.defaultTargetLanguage,
            onSelect = onSelectDefaultTarget,
            onDismiss = { showTargetPicker = false }
        )
    }
}

@Composable
private fun InfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    tint: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
