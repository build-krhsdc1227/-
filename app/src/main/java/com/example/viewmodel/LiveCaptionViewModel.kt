package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserPreferences
import com.example.data.repository.TranscriptionRepository
import com.example.live.LiveAiEngine
import com.example.live.LiveCaptionSessionManager
import com.example.live.LiveCaptionState
import com.example.live.LiveCaptureMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface LiveEvent {
    data class SavedToProject(val projectId: Long) : LiveEvent
    data class ShowMessage(val message: String) : LiveEvent
}

class LiveCaptionViewModel(
    private val repository: TranscriptionRepository,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    val liveState: StateFlow<LiveCaptionState> = LiveCaptionSessionManager.state

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserPreferences()
        )

    private val _events = MutableSharedFlow<LiveEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<LiveEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.preferencesFlow.collect { prefs ->
                if (!liveState.value.isRunning) {
                    LiveCaptionSessionManager.updateLanguages(
                        sourceLanguage = prefs.defaultSourceLanguage,
                        targetLanguage = prefs.defaultTargetLanguage
                    )
                    val engine = try {
                        LiveAiEngine.valueOf(prefs.liveAiEngine)
                    } catch (_: Exception) {
                        LiveAiEngine.CLOUD_GEMINI
                    }
                    LiveCaptionSessionManager.updateAiEngine(engine)
                    LiveCaptionSessionManager.updateOverlayEnabled(prefs.liveOverlayEnabled)
                    LiveCaptionSessionManager.updateTranscriptionOnly(prefs.transcriptionOnly)
                }
            }
        }
    }

    fun selectCaptureMode(mode: LiveCaptureMode) {
        LiveCaptionSessionManager.updateMode(mode)
    }

    fun selectAiEngine(engine: LiveAiEngine) {
        LiveCaptionSessionManager.updateAiEngine(engine)
        viewModelScope.launch { preferencesRepository.setLiveAiEngine(engine.name) }
    }

    fun setOverlayEnabled(enabled: Boolean) {
        LiveCaptionSessionManager.updateOverlayEnabled(enabled)
        viewModelScope.launch { preferencesRepository.setLiveOverlayEnabled(enabled) }
    }

    fun setTranscriptionOnly(enabled: Boolean) {
        LiveCaptionSessionManager.updateTranscriptionOnly(enabled)
        viewModelScope.launch { preferencesRepository.setTranscriptionOnly(enabled) }
    }

    fun updateSourceLanguage(code: String) {
        LiveCaptionSessionManager.updateLanguages(
            sourceLanguage = code,
            targetLanguage = liveState.value.targetLanguage
        )
        viewModelScope.launch { preferencesRepository.setDefaultSourceLanguage(code) }
    }

    fun updateTargetLanguage(code: String) {
        LiveCaptionSessionManager.updateLanguages(
            sourceLanguage = liveState.value.sourceLanguage,
            targetLanguage = code
        )
        viewModelScope.launch { preferencesRepository.setDefaultTargetLanguage(code) }
    }

    fun dismissError() {
        LiveCaptionSessionManager.dismissError()
    }

    fun clearHistory() {
        LiveCaptionSessionManager.clearEntries()
    }

    fun saveSessionToLibrary(title: String) {
        val snapshot = liveState.value
        if (snapshot.entries.isEmpty()) {
            viewModelScope.launch {
                _events.emit(LiveEvent.ShowMessage("保存する字幕ログがありません"))
            }
            return
        }
        viewModelScope.launch {
            try {
                val projectId = repository.saveLiveSessionToProject(
                    title = title,
                    sourceLanguage = snapshot.sourceLanguage,
                    targetLanguage = snapshot.targetLanguage,
                    entries = snapshot.entries
                )
                _events.emit(LiveEvent.SavedToProject(projectId))
            } catch (e: Exception) {
                _events.emit(
                    LiveEvent.ShowMessage(e.localizedMessage ?: "保存に失敗しました")
                )
            }
        }
    }

    class Factory(
        private val repository: TranscriptionRepository,
        private val preferencesRepository: PreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LiveCaptionViewModel(repository, preferencesRepository) as T
        }
    }
}
