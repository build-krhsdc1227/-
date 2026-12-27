package com.example.viewmodel

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesRepository
import com.example.data.local.ProjectWithSegments
import com.example.data.local.SubtitleSegmentEntity
import com.example.data.local.UserPreferences
import com.example.data.model.ExportFormat
import com.example.data.model.ExportLanguageMode
import com.example.data.model.SubtitleDisplayMode
import com.example.data.repository.TranscriptionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ProcessingState {
    data object Idle : ProcessingState
    data class ExtractingAudio(val message: String) : ProcessingState
    data class Transcribing(val message: String) : ProcessingState
    data class Translating(val completed: Int, val total: Int) : ProcessingState
    data class Error(val message: String) : ProcessingState
}

sealed interface EditorEvent {
    data class ShowMessage(val message: String) : EditorEvent
    data class ShareFileReady(val uri: Uri, val mimeType: String, val title: String) : EditorEvent
    data object ProjectDeleted : EditorEvent
}

class EditorViewModel(
    private val projectId: Long,
    private val autoStartTranscribe: Boolean,
    private val repository: TranscriptionRepository,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    val projectWithSegments: StateFlow<ProjectWithSegments?> = repository
        .observeProjectWithSegments(projectId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserPreferences()
        )

    private val _processingState = MutableStateFlow<ProcessingState>(ProcessingState.Idle)
    val processingState: StateFlow<ProcessingState> = _processingState.asStateFlow()

    private val _displayMode = MutableStateFlow(SubtitleDisplayMode.BILINGUAL)
    val displayMode: StateFlow<SubtitleDisplayMode> = _displayMode.asStateFlow()

    private val _showOverlay = MutableStateFlow(true)
    val showOverlay: StateFlow<Boolean> = _showOverlay.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _exportFormat = MutableStateFlow(ExportFormat.SRT)
    val exportFormat: StateFlow<ExportFormat> = _exportFormat.asStateFlow()

    private val _exportLanguageMode = MutableStateFlow(ExportLanguageMode.BILINGUAL)
    val exportLanguageMode: StateFlow<ExportLanguageMode> = _exportLanguageMode.asStateFlow()

    private val _events = MutableSharedFlow<EditorEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<EditorEvent> = _events.asSharedFlow()

    private var didAutoStart = false

    init {
        if (autoStartTranscribe) {
            viewModelScope.launch {
                projectWithSegments.collect { data ->
                    if (data != null && !didAutoStart && data.segments.isEmpty()) {
                        didAutoStart = true
                        startTranscription()
                    }
                }
            }
        }
    }

    fun startTranscription() {
        val current = projectWithSegments.value ?: return
        if (_processingState.value is ProcessingState.ExtractingAudio ||
            _processingState.value is ProcessingState.Transcribing ||
            _processingState.value is ProcessingState.Translating
        ) return

        viewModelScope.launch {
            try {
                val count = repository.transcribeProjectWithGemini(
                    projectId = projectId,
                    sourceLanguage = current.project.sourceLanguage,
                    promptHint = preferences.value.whisperPromptHint,
                    onStageChanged = { stage ->
                        _processingState.value = if (stage == "extracting") {
                            ProcessingState.ExtractingAudio("動画から音声トラックを抽出中…")
                        } else {
                            ProcessingState.Transcribing("Geminiで文字起こし中…")
                        }
                    }
                )
                _processingState.value = ProcessingState.Idle
                _events.emit(EditorEvent.ShowMessage("${count}件の字幕を生成しました"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Transcription failed", e)
                _processingState.value = ProcessingState.Error(
                    e.localizedMessage ?: "文字起こしに失敗しました。"
                )
            }
        }
    }

    fun startTranslation(targetLanguage: String? = null) {
        val current = projectWithSegments.value ?: return
        if (current.segments.isEmpty()) {
            _processingState.value = ProcessingState.Error("先にGeminiで字幕を生成してください。")
            return
        }
        if (_processingState.value is ProcessingState.ExtractingAudio ||
            _processingState.value is ProcessingState.Transcribing ||
            _processingState.value is ProcessingState.Translating
        ) return

        val lang = targetLanguage ?: current.project.targetLanguage
        viewModelScope.launch {
            try {
                _processingState.value = ProcessingState.Translating(0, current.segments.size)
                val useOnDevice = preferences.value.useOnDeviceTranslation
                repository.translateProjectSubtitles(
                    projectId = projectId,
                    targetLanguage = lang,
                    useOnDevice = useOnDevice,
                    onProgress = { done, total ->
                        _processingState.value = ProcessingState.Translating(done, total)
                    }
                )
                _processingState.value = ProcessingState.Idle
                _displayMode.value = SubtitleDisplayMode.BILINGUAL
                _events.emit(
                    EditorEvent.ShowMessage(
                        if (useOnDevice) "オンデバイスAIで翻訳が完了しました" else "自動翻訳が完了しました"
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Translation failed", e)
                _processingState.value = ProcessingState.Error(
                    e.localizedMessage ?: "自動翻訳に失敗しました。"
                )
            }
        }
    }

    fun dismissError() {
        if (_processingState.value is ProcessingState.Error) {
            _processingState.value = ProcessingState.Idle
        }
    }

    fun updateLanguages(sourceLanguage: String, targetLanguage: String) {
        viewModelScope.launch {
            repository.updateProjectLanguages(projectId, sourceLanguage, targetLanguage)
        }
    }

    fun setDisplayMode(mode: SubtitleDisplayMode) {
        _displayMode.value = mode
    }

    fun toggleOverlay() {
        _showOverlay.value = !_showOverlay.value
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setExportFormat(format: ExportFormat) {
        _exportFormat.value = format
    }

    fun setExportLanguageMode(mode: ExportLanguageMode) {
        _exportLanguageMode.value = mode
    }

    fun saveSegmentEdit(
        segment: SubtitleSegmentEntity,
        startMs: Long,
        endMs: Long,
        originalText: String,
        translatedText: String
    ) {
        viewModelScope.launch {
            repository.updateSegment(
                segment.copy(
                    startMs = startMs.coerceAtLeast(0L),
                    endMs = endMs.coerceAtLeast(startMs + 300L),
                    originalText = originalText.trim(),
                    translatedText = translatedText.trim()
                )
            )
            _events.emit(EditorEvent.ShowMessage("字幕を更新しました"))
        }
    }

    fun addManualSegment(
        startMs: Long,
        endMs: Long,
        originalText: String,
        translatedText: String
    ) {
        viewModelScope.launch {
            repository.addSegment(projectId, startMs, endMs, originalText, translatedText)
            _events.emit(EditorEvent.ShowMessage("字幕を追加しました"))
        }
    }

    fun deleteSegment(segmentId: Long) {
        viewModelScope.launch {
            repository.deleteSegment(segmentId)
        }
    }

    fun renameProject(newTitle: String) {
        viewModelScope.launch {
            repository.renameProject(projectId, newTitle)
        }
    }

    fun deleteProject() {
        viewModelScope.launch {
            repository.deleteProject(projectId)
            _events.emit(EditorEvent.ProjectDeleted)
        }
    }

    fun prepareShareExport() {
        val current = projectWithSegments.value ?: return
        if (current.segments.isEmpty()) {
            viewModelScope.launch {
                _events.emit(EditorEvent.ShowMessage("書き出す字幕がありません"))
            }
            return
        }
        viewModelScope.launch {
            try {
                val uri = repository.writeExportCacheFile(
                    title = current.project.title,
                    segments = current.segments,
                    format = _exportFormat.value,
                    languageMode = _exportLanguageMode.value
                )
                _events.emit(
                    EditorEvent.ShareFileReady(
                        uri = uri,
                        mimeType = _exportFormat.value.mimeType,
                        title = current.project.title
                    )
                )
            } catch (e: Exception) {
                _events.emit(
                    EditorEvent.ShowMessage(e.localizedMessage ?: "ファイル作成に失敗しました")
                )
            }
        }
    }

    fun saveExportToUri(destinationUri: Uri) {
        val current = projectWithSegments.value ?: return
        viewModelScope.launch {
            try {
                repository.writeSubtitlesToUri(
                    destinationUri = destinationUri,
                    segments = current.segments,
                    format = _exportFormat.value,
                    languageMode = _exportLanguageMode.value
                )
                _events.emit(EditorEvent.ShowMessage("字幕ファイルを保存しました"))
            } catch (e: Exception) {
                _events.emit(
                    EditorEvent.ShowMessage(e.localizedMessage ?: "保存に失敗しました")
                )
            }
        }
    }

    class Factory(
        private val projectId: Long,
        private val autoStartTranscribe: Boolean,
        private val repository: TranscriptionRepository,
        private val preferencesRepository: PreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return EditorViewModel(
                projectId = projectId,
                autoStartTranscribe = autoStartTranscribe,
                repository = repository,
                preferencesRepository = preferencesRepository
            ) as T
        }
    }

    companion object {
        private const val TAG = "EditorViewModel"
    }
}
