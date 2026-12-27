package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesRepository
import com.example.data.local.ProjectSummary
import com.example.data.local.UserPreferences
import com.example.data.repository.TranscriptionRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface StudioEvent {
    data class OpenEditor(val projectId: Long, val autoStartTranscribe: Boolean) : StudioEvent
    data class ShowMessage(val message: String) : StudioEvent
}

class StudioViewModel(
    private val repository: TranscriptionRepository,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    val projects: StateFlow<List<ProjectSummary>> = repository.observeProjectSummaries()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserPreferences()
        )

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _librarySearchQuery = MutableStateFlow("")
    val librarySearchQuery: StateFlow<String> = _librarySearchQuery.asStateFlow()

    private val _libraryStatusFilter = MutableStateFlow("ALL")
    val libraryStatusFilter: StateFlow<String> = _libraryStatusFilter.asStateFlow()

    private val _downloadedModels = MutableStateFlow<Set<String>>(emptySet())
    val downloadedModels: StateFlow<Set<String>> = _downloadedModels.asStateFlow()

    private val _downloadingModels = MutableStateFlow<Set<String>>(emptySet())
    val downloadingModels: StateFlow<Set<String>> = _downloadingModels.asStateFlow()

    private val _speechPackStatuses = MutableStateFlow<Map<String, com.example.live.SpeechPackStatus>>(emptyMap())
    val speechPackStatuses: StateFlow<Map<String, com.example.live.SpeechPackStatus>> = _speechPackStatuses.asStateFlow()

    private val _downloadingSpeechPacks = MutableStateFlow<Set<String>>(emptySet())
    val downloadingSpeechPacks: StateFlow<Set<String>> = _downloadingSpeechPacks.asStateFlow()

    private val _speechPackProgress = MutableStateFlow<Map<String, Int>>(emptyMap())
    val speechPackProgress: StateFlow<Map<String, Int>> = _speechPackProgress.asStateFlow()

    private val _events = MutableSharedFlow<StudioEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<StudioEvent> = _events.asSharedFlow()

    init {
        refreshDownloadedModels()
    }

    fun refreshDownloadedModels() {
        viewModelScope.launch {
            try {
                val latest = repository.getDownloadedOnDeviceModels()
                // Preserve optimistic entries if Play Services' list query returns partial results briefly.
                _downloadedModels.value = _downloadedModels.value + latest
                if (latest.isNotEmpty()) {
                    _downloadedModels.value = latest
                }
            } catch (_: Exception) {
                // Keep existing state on transient query failure rather than wiping to emptySet().
            }
        }
    }

    fun refreshSpeechPackStatuses(context: android.content.Context) {
        val appContext = context.applicationContext
        val managedLanguages = com.example.data.remote.OnDeviceTranslationService.popularLanguageCodes.take(7)
        viewModelScope.launch {
            val updated = _speechPackStatuses.value.toMutableMap()
            for (code in managedLanguages) {
                val status = com.example.live.OnDeviceSpeechEngine.checkSpeechPackSupport(appContext, code)
                updated[code] = status
                _speechPackStatuses.value = updated.toMap()
            }
        }
    }

    fun downloadSpeechPack(context: android.content.Context, code: String) {
        if (code in _downloadingSpeechPacks.value) return
        val appContext = context.applicationContext
        _downloadingSpeechPacks.value = _downloadingSpeechPacks.value + code
        _speechPackProgress.value = _speechPackProgress.value + (code to 0)
        com.example.live.OnDeviceSpeechEngine.triggerSpeechPackDownload(
            context = appContext,
            appLanguageCode = code,
            onProgress = { pct ->
                _speechPackProgress.value = _speechPackProgress.value + (code to pct)
            },
            onComplete = { result ->
                _downloadingSpeechPacks.value = _downloadingSpeechPacks.value - code
                _speechPackProgress.value = _speechPackProgress.value - code
                viewModelScope.launch {
                    result.onSuccess { installedNow ->
                        if (installedNow) {
                            _speechPackStatuses.value = _speechPackStatuses.value +
                                (code to com.example.live.SpeechPackStatus.INSTALLED)
                            _events.emit(StudioEvent.ShowMessage("端末内音声認識パックを取得しました"))
                        } else {
                            _speechPackStatuses.value = _speechPackStatuses.value +
                                (code to com.example.live.SpeechPackStatus.PENDING)
                            _events.emit(StudioEvent.ShowMessage("音声認識パックのダウンロードを開始しました。完了後に自動で反映されます。"))
                        }
                        refreshSpeechPackStatuses(appContext)
                    }.onFailure { err ->
                        _events.emit(
                            StudioEvent.ShowMessage(
                                err.localizedMessage ?: "音声認識パックの取得に失敗しました"
                            )
                        )
                    }
                }
            }
        )
    }

    fun downloadOnDeviceModel(code: String) {
        if (code in _downloadingModels.value) return
        viewModelScope.launch {
            _downloadingModels.value = _downloadingModels.value + code
            try {
                val normalized = com.example.data.remote.OnDeviceTranslationService.normalizeToAppCode(code)
                repository.downloadOnDeviceModel(code)
                // Immediately reflect the confirmed download so UI never flashes "未ダウンロード".
                _downloadedModels.value = _downloadedModels.value + normalized
                try {
                    val refreshed = repository.getDownloadedOnDeviceModels()
                    _downloadedModels.value = refreshed + normalized
                } catch (_: Exception) {
                }
                _events.emit(StudioEvent.ShowMessage("オンデバイス翻訳パックを取得しました"))
            } catch (e: Exception) {
                _events.emit(
                    StudioEvent.ShowMessage(
                        e.localizedMessage ?: "翻訳パックのダウンロードに失敗しました"
                    )
                )
            } finally {
                _downloadingModels.value = _downloadingModels.value - code
            }
        }
    }

    fun deleteOnDeviceModel(code: String) {
        viewModelScope.launch {
            try {
                val normalized = com.example.data.remote.OnDeviceTranslationService.normalizeToAppCode(code)
                repository.deleteOnDeviceModel(code)
                _downloadedModels.value = _downloadedModels.value - normalized
                try {
                    _downloadedModels.value = repository.getDownloadedOnDeviceModels()
                } catch (_: Exception) {
                }
                _events.emit(StudioEvent.ShowMessage("翻訳パックを削除しました"))
            } catch (e: Exception) {
                _events.emit(
                    StudioEvent.ShowMessage(
                        e.localizedMessage ?: "翻訳パックの削除に失敗しました"
                    )
                )
            }
        }
    }

    fun onVideoSelected(uri: Uri) {
        if (_isImporting.value) return
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val prefs = preferences.value
                val projectId = repository.createProjectFromVideo(
                    uri = uri,
                    defaultSourceLanguage = prefs.defaultSourceLanguage,
                    defaultTargetLanguage = prefs.defaultTargetLanguage
                )
                _events.emit(
                    StudioEvent.OpenEditor(
                        projectId = projectId,
                        autoStartTranscribe = true
                    )
                )
            } catch (e: Exception) {
                _events.emit(
                    StudioEvent.ShowMessage(
                        e.localizedMessage ?: "動画の読み込みに失敗しました。"
                    )
                )
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun deleteProject(projectId: Long) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
            _events.emit(StudioEvent.ShowMessage("プロジェクトを削除しました"))
        }
    }

    fun updateSearchQuery(query: String) {
        _librarySearchQuery.value = query
    }

    fun updateStatusFilter(status: String) {
        _libraryStatusFilter.value = status
    }

    fun setDefaultSourceLanguage(code: String) {
        viewModelScope.launch { preferencesRepository.setDefaultSourceLanguage(code) }
    }

    fun setDefaultTargetLanguage(code: String) {
        viewModelScope.launch { preferencesRepository.setDefaultTargetLanguage(code) }
    }

    fun setSubtitleFontSize(sizeSp: Float) {
        viewModelScope.launch { preferencesRepository.setSubtitleFontSize(sizeSp) }
    }

    fun setShowSubtitleBackground(show: Boolean) {
        viewModelScope.launch { preferencesRepository.setShowSubtitleBackground(show) }
    }

    fun setWhisperPromptHint(hint: String) {
        viewModelScope.launch { preferencesRepository.setWhisperPromptHint(hint) }
    }

    fun setUseOnDeviceTranslation(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setUseOnDeviceTranslation(enabled) }
    }

    fun setTranscriptionOnly(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setTranscriptionOnly(enabled) }
    }

    class Factory(
        private val repository: TranscriptionRepository,
        private val preferencesRepository: PreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return StudioViewModel(repository, preferencesRepository) as T
        }
    }
}
