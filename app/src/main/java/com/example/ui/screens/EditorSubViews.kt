package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.SubtitleSegmentEntity
import com.example.data.local.VideoProjectEntity
import com.example.data.model.ExportFormat
import com.example.data.model.ExportLanguageMode
import com.example.data.model.SubtitleFormatter
import com.example.data.model.SupportedLanguages
import com.example.ui.components.LanguagePickerDialog
import com.example.ui.components.LanguageSelectorChip
import com.example.ui.components.WhisperKeyStatusBanner
import com.example.ui.theme.TimecodeFontFamily

@Composable
fun EditorTranslateTab(
    project: VideoProjectEntity,
    segmentCount: Int,
    translatedCount: Int,
    isBusy: Boolean,
    onUpdateLanguages: (source: String, target: String) -> Unit,
    onTranscribe: () -> Unit,
    onTranslate: (targetLanguage: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSourcePicker by remember { mutableStateOf(false) }
    var showTargetPicker by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {

        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.label_model_whisper),
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (project.detectedLanguage.isNotBlank()) {
                        Text(
                            text = "検出された言語: ${project.detectedLanguage}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    LanguageSelectorChip(
                        label = stringResource(R.string.label_source_language),
                        selectedValue = SupportedLanguages.sourceLabel(project.sourceLanguage),
                        onClick = { showSourcePicker = true },
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("editor_source_lang_chip")
                    )
                    Button(
                        onClick = onTranscribe,
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("editor_retranscribe_btn")
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (segmentCount > 0) "Geminiで再文字起こし" else stringResource(R.string.action_generate_subtitles)
                        )
                    }
                }
            }
        }

        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.label_translation_engine),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "翻訳済み: $translatedCount / $segmentCount 行",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    LanguageSelectorChip(
                        label = stringResource(R.string.label_target_language),
                        selectedValue = SupportedLanguages.targetLabel(project.targetLanguage),
                        onClick = { showTargetPicker = true },
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.testTag("editor_target_lang_chip")
                    )
                    Button(
                        onClick = { onTranslate(project.targetLanguage) },
                        enabled = !isBusy && segmentCount > 0,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("editor_translate_all_btn")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("${SupportedLanguages.targetLabel(project.targetLanguage)}へ一括自動翻訳")
                    }
                }
            }
        }
    }

    if (showSourcePicker) {
        LanguagePickerDialog(
            title = stringResource(R.string.label_source_language),
            options = SupportedLanguages.sourceLanguages,
            selectedCode = project.sourceLanguage,
            onSelect = { onUpdateLanguages(it, project.targetLanguage) },
            onDismiss = { showSourcePicker = false }
        )
    }

    if (showTargetPicker) {
        LanguagePickerDialog(
            title = stringResource(R.string.label_target_language),
            options = SupportedLanguages.targetLanguages,
            selectedCode = project.targetLanguage,
            onSelect = { onUpdateLanguages(project.sourceLanguage, it) },
            onDismiss = { showTargetPicker = false }
        )
    }
}

@Composable
fun EditorExportTab(
    segments: List<SubtitleSegmentEntity>,
    exportFormat: ExportFormat,
    exportLanguageMode: ExportLanguageMode,
    onSelectFormat: (ExportFormat) -> Unit,
    onSelectLanguageMode: (ExportLanguageMode) -> Unit,
    onCopy: (String) -> Unit,
    onSaveToDevice: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewText = remember(segments, exportFormat, exportLanguageMode) {
        if (segments.isEmpty()) {
            ""
        } else {
            SubtitleFormatter.formatSubtitles(segments, exportFormat, exportLanguageMode)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.export_format_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = exportFormat == fmt,
                            onClick = { onSelectFormat(fmt) },
                            label = { Text(fmt.label) },
                            modifier = Modifier.testTag("export_format_${fmt.extension}")
                        )
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.export_content_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExportLanguageMode.entries.forEach { mode ->
                        FilterChip(
                            selected = exportLanguageMode == mode,
                            onClick = { onSelectLanguageMode(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("export_lang_${mode.name.lowercase()}")
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSaveToDevice,
                    enabled = segments.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_save_button")
                ) {
                    Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_save_to_device))
                }
                OutlinedButton(
                    onClick = onShare,
                    enabled = segments.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_share_button")
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_share_subtitles))
                }
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.export_preview_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = { onCopy(previewText) },
                            enabled = previewText.isNotBlank(),
                            modifier = Modifier.testTag("export_copy_button")
                        ) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_copy))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 280.dp)
                            .background(
                                MaterialTheme.colorScheme.surface,
                                MaterialTheme.shapes.small
                            )
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = previewText.ifBlank { "字幕データがまだありません。" },
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = TimecodeFontFamily
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EditSegmentDialog(
    title: String,
    initialStartMs: Long,
    initialEndMs: Long,
    initialOriginal: String,
    initialTranslated: String,
    onSave: (startMs: Long, endMs: Long, original: String, translated: String) -> Unit,
    onDismiss: () -> Unit
) {
    var startText by remember { mutableStateOf(SubtitleFormatter.formatPreciseTime(initialStartMs, '.')) }
    var endText by remember { mutableStateOf(SubtitleFormatter.formatPreciseTime(initialEndMs, '.')) }
    var originalText by remember { mutableStateOf(initialOriginal) }
    var translatedText by remember { mutableStateOf(initialTranslated) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startText,
                        onValueChange = { startText = it; validationError = null },
                        label = { Text(stringResource(R.string.label_start_time)) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("edit_segment_start_input")
                    )
                    OutlinedTextField(
                        value = endText,
                        onValueChange = { endText = it; validationError = null },
                        label = { Text(stringResource(R.string.label_end_time)) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("edit_segment_end_input")
                    )
                }
                OutlinedTextField(
                    value = originalText,
                    onValueChange = { originalText = it; validationError = null },
                    label = { Text(stringResource(R.string.label_original_text)) },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_segment_original_input")
                )
                OutlinedTextField(
                    value = translatedText,
                    onValueChange = { translatedText = it },
                    label = { Text(stringResource(R.string.label_translated_text)) },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_segment_translated_input")
                )
                validationError?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sMs = SubtitleFormatter.parseTimeInputToMs(startText)
                    val eMs = SubtitleFormatter.parseTimeInputToMs(endText)
                    when {
                        sMs == null || eMs == null ->
                            validationError = "時間は 00:00:05.000 形式で入力してください"
                        eMs <= sMs ->
                            validationError = "終了時間は開始時間より後にしてください"
                        originalText.isBlank() ->
                            validationError = "原文を入力してください"
                        else -> {
                            onSave(sMs, eMs, originalText, translatedText)
                            onDismiss()
                        }
                    }
                },
                modifier = Modifier.testTag("save_segment_dialog_btn")
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
