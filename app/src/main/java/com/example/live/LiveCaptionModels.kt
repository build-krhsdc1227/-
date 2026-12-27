package com.example.live

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class LiveCaptureMode(val label: String) {
    INTERNAL_AUDIO("内部音声"),
    MICROPHONE("マイク集音")
}

enum class LiveAiEngine(val label: String, val badge: String) {
    CLOUD_GEMINI("Gemini クラウド", "GEMINI"),
    HYBRID("ハイブリッド", "HYBRID"),
    ON_DEVICE("オンデバイスAI", "ON-DEVICE")
}

data class LivePlatformPreset(
    val id: String,
    val name: String,
    val url: String,
    val badge: String
)

val livePlatformPresets: List<LivePlatformPreset> = listOf(
    LivePlatformPreset(
        id = "youtube",
        name = "YouTube",
        url = "https://m.youtube.com/",
        badge = "動画・ライブ"
    ),
    LivePlatformPreset(
        id = "weverse",
        name = "Weverse",
        url = "https://weverse.io/",
        badge = "LIVE・配信"
    ),
    LivePlatformPreset(
        id = "twitch",
        name = "Twitch",
        url = "https://m.twitch.tv/",
        badge = "配信"
    ),
    LivePlatformPreset(
        id = "abema",
        name = "ABEMA",
        url = "https://abema.tv/",
        badge = "TV・動画"
    )
)

data class LiveTranscriptEntry(
    val id: Long,
    val startMs: Long,
    val endMs: Long,
    val originalText: String,
    val translatedText: String = "",
    val detectedLanguage: String = ""
)

data class LiveCaptionState(
    val isRunning: Boolean = false,
    val isProcessingChunk: Boolean = false,
    val captureMode: LiveCaptureMode = LiveCaptureMode.INTERNAL_AUDIO,
    val aiEngine: LiveAiEngine = LiveAiEngine.CLOUD_GEMINI,
    val overlayEnabled: Boolean = true,
    val overlayVisible: Boolean = false,
    val transcriptionOnly: Boolean = false,
    val sourceLanguage: String = "auto",
    val targetLanguage: String = "ja",
    val audioLevel: Float = 0f,
    val consecutiveSilentChunks: Int = 0,
    val elapsedMs: Long = 0L,
    val partialOriginal: String = "",
    val latestOriginal: String = "",
    val latestTranslated: String = "",
    val entries: List<LiveTranscriptEntry> = emptyList(),
    val statusMessage: String = "",
    val errorMessage: String? = null
)

object LiveCaptionSessionManager {
    private val _state = MutableStateFlow(LiveCaptionState())
    val state: StateFlow<LiveCaptionState> = _state.asStateFlow()

    fun updateMode(mode: LiveCaptureMode) {
        _state.update { it.copy(captureMode = mode) }
    }

    fun updateAiEngine(engine: LiveAiEngine) {
        _state.update { it.copy(aiEngine = engine) }
    }

    fun updateOverlayEnabled(enabled: Boolean) {
        _state.update { it.copy(overlayEnabled = enabled) }
    }

    fun updateOverlayVisible(visible: Boolean) {
        _state.update { it.copy(overlayVisible = visible) }
    }

    fun updateTranscriptionOnly(enabled: Boolean) {
        _state.update {
            it.copy(
                transcriptionOnly = enabled,
                latestTranslated = if (enabled) "" else it.latestTranslated
            )
        }
    }

    fun updateLanguages(sourceLanguage: String, targetLanguage: String) {
        _state.update {
            it.copy(
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage
            )
        }
    }

    fun onSessionStarted(
        mode: LiveCaptureMode,
        engine: LiveAiEngine,
        sourceLanguage: String,
        targetLanguage: String,
        transcriptionOnly: Boolean = false
    ) {
        _state.update {
            it.copy(
                isRunning = true,
                isProcessingChunk = false,
                captureMode = mode,
                aiEngine = engine,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                transcriptionOnly = transcriptionOnly,
                latestTranslated = if (transcriptionOnly) "" else it.latestTranslated,
                audioLevel = 0f,
                consecutiveSilentChunks = 0,
                elapsedMs = 0L,
                partialOriginal = "",
                statusMessage = when (engine) {
                    LiveAiEngine.ON_DEVICE -> "オンデバイスAIで音声を待機中…"
                    LiveAiEngine.HYBRID -> "ハイブリッドAIで音声を待機中…"
                    LiveAiEngine.CLOUD_GEMINI -> "音声を待機中…動画を再生してください"
                },
                errorMessage = null
            )
        }
    }

    fun onSessionStopped() {
        _state.update {
            it.copy(
                isRunning = false,
                isProcessingChunk = false,
                overlayVisible = false,
                partialOriginal = "",
                audioLevel = 0f,
                statusMessage = ""
            )
        }
    }

    fun updateAudioLevel(level: Float, elapsedMs: Long) {
        _state.update {
            it.copy(
                audioLevel = level.coerceIn(0f, 1f),
                elapsedMs = elapsedMs
            )
        }
    }

    fun updatePartialText(text: String) {
        _state.update {
            it.copy(
                partialOriginal = text,
                consecutiveSilentChunks = 0,
                statusMessage = "オンデバイス音声認識中…"
            )
        }
    }

    fun markProcessing(processing: Boolean, message: String = "") {
        _state.update {
            it.copy(
                isProcessingChunk = processing,
                statusMessage = message.ifBlank { it.statusMessage }
            )
        }
    }

    fun recordSilentChunk() {
        _state.update {
            it.copy(
                consecutiveSilentChunks = it.consecutiveSilentChunks + 1,
                statusMessage = "音声を待機中…動画を再生してください"
            )
        }
    }

    fun addEntry(entry: LiveTranscriptEntry) {
        _state.update { current ->
            val engineLabel = when (current.aiEngine) {
                LiveAiEngine.ON_DEVICE -> "オンデバイスAI文字起こし中"
                LiveAiEngine.HYBRID -> "ハイブリッド文字起こし中"
                LiveAiEngine.CLOUD_GEMINI -> "Geminiリアルタイム文字起こし中"
            }
            current.copy(
                consecutiveSilentChunks = 0,
                partialOriginal = "",
                latestOriginal = entry.originalText,
                latestTranslated = if (current.transcriptionOnly) "" else entry.translatedText.ifBlank { current.latestTranslated },
                entries = current.entries + entry,
                statusMessage = engineLabel,
                errorMessage = null
            )
        }
    }

    fun reportError(message: String) {
        _state.update {
            it.copy(
                errorMessage = message,
                isProcessingChunk = false
            )
        }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun clearEntries() {
        _state.update {
            it.copy(
                entries = emptyList(),
                partialOriginal = "",
                latestOriginal = "",
                latestTranslated = "",
                consecutiveSilentChunks = 0,
                elapsedMs = 0L,
                errorMessage = null
            )
        }
    }
}
