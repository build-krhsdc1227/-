package com.example.live

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.ModelDownloadListener
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.data.model.SupportedLanguages
import com.example.data.remote.WavEncoder
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

enum class SpeechPackStatus {
    INSTALLED,
    PENDING,
    DOWNLOADABLE,
    UNSUPPORTED,
    UNKNOWN
}

/**
 * Continuous on-device speech recognizer built on Android SpeechRecognizer.
 * - Prefers [SpeechRecognizer.createOnDeviceSpeechRecognizer] on Android 12+ (API 31+).
 * - Supports Microphone mode (all supported versions) AND Internal Audio mode via
 *   [RecognizerIntent.EXTRA_AUDIO_SOURCE] + [RecognizerIntent.EXTRA_SEGMENTED_SESSION]
 *   on Android 13+ (API 33+).
 */
class OnDeviceSpeechEngine(
    private val context: Context,
    private val onPartialText: (String) -> Unit,
    private val onFinalText: (String) -> Unit,
    private val onRmsNormalized: (Float) -> Unit,
    private val onErrorMessage: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isActive = false
    private var isPipeMode = false
    private var activeReadDescriptor: ParcelFileDescriptor? = null
    private var languageTag: String = "ja-JP"
    private var usingDedicatedOnDeviceApi = false

    val isUsingOnDeviceApi: Boolean
        get() = usingDedicatedOnDeviceApi

    fun start(sourceLanguageCode: String) {
        languageTag = toBcp47LanguageTag(sourceLanguageCode)
        isPipeMode = false
        isActive = true
        mainHandler.post {
            if (!isActive) return@post
            createRecognizerIfNeeded()
            startMicrophoneListeningInternal()
        }
    }

    fun startWithAudioPipe(
        sourceLanguageCode: String,
        audioReadDescriptor: ParcelFileDescriptor
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            try {
                audioReadDescriptor.close()
            } catch (_: Exception) {
            }
            onErrorMessage("オンデバイスAIの内部音声キャプチャはAndroid 13以降で利用できます。ハイブリッドまたはGeminiクラウドをお試しください。")
            return
        }
        languageTag = toBcp47LanguageTag(sourceLanguageCode)
        isPipeMode = true
        activeReadDescriptor = audioReadDescriptor
        isActive = true
        mainHandler.post {
            if (!isActive) {
                closeReadDescriptor()
                return@post
            }
            createRecognizerIfNeeded()
            startPipeListeningInternal(audioReadDescriptor)
        }
    }

    fun updateLanguage(sourceLanguageCode: String) {
        languageTag = toBcp47LanguageTag(sourceLanguageCode)
    }

    fun stop() {
        isActive = false
        mainHandler.removeCallbacksAndMessages(null)
        closeReadDescriptor()
        mainHandler.post {
            try {
                recognizer?.stopListening()
                recognizer?.cancel()
                recognizer?.destroy()
            } catch (_: Exception) {
            }
            recognizer = null
        }
    }

    private fun closeReadDescriptor() {
        try {
            activeReadDescriptor?.close()
        } catch (_: Exception) {
        }
        activeReadDescriptor = null
    }

    private fun createRecognizerIfNeeded() {
        if (recognizer != null) return
        val canUseOnDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

        usingDedicatedOnDeviceApi = canUseOnDevice
        recognizer = if (canUseOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Log.i(TAG, "Using Android on-device SpeechRecognizer API (pipe=$isPipeMode)")
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            Log.i(TAG, "Falling back to SpeechRecognizer with EXTRA_PREFER_OFFLINE (pipe=$isPipeMode)")
            SpeechRecognizer.createSpeechRecognizer(context)
        }.apply {
            setRecognitionListener(listener)
        }
    }

    private fun startMicrophoneListeningInternal() {
        if (!isActive) return
        val rec = recognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
        }
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start microphone SpeechRecognizer", e)
            onErrorMessage(e.localizedMessage ?: "オンデバイス音声認識の開始に失敗しました。")
        }
    }

    private fun startPipeListeningInternal(readPfd: ParcelFileDescriptor) {
        if (!isActive || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val rec = recognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, readPfd)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, WavEncoder.SAMPLE_RATE)
            putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        }
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start pipe SpeechRecognizer", e)
            onErrorMessage(
                "オンデバイス内部音声認識を開始できませんでした。ハイブリッドまたはGeminiクラウドモードをお試しください。"
            )
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (!isActive || isPipeMode) return
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    private val restartRunnable = Runnable {
        if (!isActive || isPipeMode) return@Runnable
        createRecognizerIfNeeded()
        startMicrophoneListeningInternal()
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            if (!isPipeMode) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                onRmsNormalized(normalized)
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            if (!isActive) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    if (!isPipeMode) scheduleRestart(220L)
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    if (!isPipeMode) scheduleRestart(500L)
                }
                SpeechRecognizer.ERROR_CLIENT -> {
                    if (!isPipeMode) scheduleRestart(400L)
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    onErrorMessage("音声認識に必要な権限が不足しています。")
                }
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                    onErrorMessage(
                        "選択した言語（$languageTag）の端末内「音声認識パック」が未取得です。設定画面の「音声認識パック」から取得してください（ML Kit翻訳パックとは別データです）。"
                    )
                }
                SpeechRecognizer.ERROR_AUDIO -> {
                    if (isPipeMode) {
                        onErrorMessage("端末の音声認識エンジンが内部音声入力に対応していない可能性があります。ハイブリッドモードをお試しください。")
                    } else {
                        scheduleRestart(600L)
                    }
                }
                else -> {
                    Log.w(TAG, "SpeechRecognizer error code: $error (pipe=$isPipeMode)")
                    if (!isPipeMode) scheduleRestart(600L)
                }
            }
        }

        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotBlank()) {
                onFinalText(text)
            }
            if (!isPipeMode) {
                scheduleRestart(180L)
            }
        }

        override fun onSegmentResults(segmentResults: Bundle) {
            val text = segmentResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotBlank()) {
                onFinalText(text)
            }
        }

        override fun onEndOfSegmentedSession() {
            Log.i(TAG, "Segmented on-device recognition session ended")
            closeReadDescriptor()
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotBlank()) {
                onPartialText(text)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    companion object {
        private const val TAG = "OnDeviceSpeechEngine"

        fun isOnDeviceSupported(context: Context): Boolean {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        }

        private val supportExecutor = Executors.newSingleThreadExecutor()

        /**
         * Queries Android 13+ SpeechRecognizer for whether the OS offline speech recognition pack
         * for [appLanguageCode] (e.g., "ko" -> "ko-KR") is installed, pending, or downloadable.
         * Note: this pack is separate from ML Kit's translation model pack.
         */
        suspend fun checkSpeechPackSupport(
            context: Context,
            appLanguageCode: String
        ): SpeechPackStatus {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                return SpeechPackStatus.UNKNOWN
            }
            if (!isOnDeviceSupported(context)) {
                return SpeechPackStatus.UNSUPPORTED
            }
            val bcp47 = toBcp47LanguageTag(appLanguageCode)
            val baseLang = bcp47.substringBefore('-').lowercase()

            return suspendCancellableCoroutine { cont ->
                val mainHandler = Handler(Looper.getMainLooper())
                mainHandler.post {
                    var rec: SpeechRecognizer? = null
                    try {
                        rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, bcp47)
                            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                        }
                        val localRec = rec
                        rec.checkRecognitionSupport(
                            intent,
                            supportExecutor,
                            object : RecognitionSupportCallback {
                                override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                                    val matches: (List<String>) -> Boolean = { list ->
                                        list.any { item ->
                                            val lower = item.trim().lowercase()
                                            lower == bcp47.lowercase() || lower.startsWith("$baseLang-") || lower == baseLang
                                        }
                                    }
                                    val status = when {
                                        matches(recognitionSupport.installedOnDeviceLanguages) -> SpeechPackStatus.INSTALLED
                                        matches(recognitionSupport.pendingOnDeviceLanguages) -> SpeechPackStatus.PENDING
                                        matches(recognitionSupport.supportedOnDeviceLanguages) -> SpeechPackStatus.DOWNLOADABLE
                                        else -> SpeechPackStatus.UNSUPPORTED
                                    }
                                    mainHandler.post {
                                        try { localRec.destroy() } catch (_: Exception) {}
                                    }
                                    if (cont.isActive) cont.resume(status)
                                }

                                override fun onError(error: Int) {
                                    Log.w(TAG, "checkRecognitionSupport failed ($bcp47): error=$error")
                                    mainHandler.post {
                                        try { localRec.destroy() } catch (_: Exception) {}
                                    }
                                    if (cont.isActive) cont.resume(SpeechPackStatus.UNKNOWN)
                                }
                            }
                        )
                        cont.invokeOnCancellation {
                            mainHandler.post {
                                try { localRec.destroy() } catch (_: Exception) {}
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed creating on-device recognizer for support check", e)
                        try { rec?.destroy() } catch (_: Exception) {}
                        if (cont.isActive) cont.resume(SpeechPackStatus.UNKNOWN)
                    }
                }
            }
        }

        /**
         * Requests Android 13+ Speech Services to download the offline speech recognition pack
         * for [appLanguageCode]. Calls [onProgress] (0..100) and [onComplete] with Result:
         * `true` = immediately installed, `false` = scheduled/pending in background.
         */
        fun triggerSpeechPackDownload(
            context: Context,
            appLanguageCode: String,
            onProgress: (Int) -> Unit,
            onComplete: (Result<Boolean>) -> Unit
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                onComplete(Result.failure(UnsupportedOperationException("Android 13以降で利用できます。端末設定から音声認識データを追加してください。")))
                return
            }
            if (!isOnDeviceSupported(context)) {
                onComplete(Result.failure(UnsupportedOperationException("この端末はオンデバイス音声認識APIに対応していません。")))
                return
            }
            val bcp47 = toBcp47LanguageTag(appLanguageCode)
            val mainHandler = Handler(Looper.getMainLooper())
            mainHandler.post {
                var rec: SpeechRecognizer? = null
                try {
                    rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                    val localRec = rec
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, bcp47)
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        rec.triggerModelDownload(
                            intent,
                            supportExecutor,
                            object : ModelDownloadListener {
                                override fun onProgress(completedPercent: Int) {
                                    mainHandler.post { onProgress(completedPercent.coerceIn(0, 100)) }
                                }

                                override fun onSuccess() {
                                    mainHandler.post {
                                        try { localRec.destroy() } catch (_: Exception) {}
                                        onComplete(Result.success(true))
                                    }
                                }

                                override fun onScheduled() {
                                    mainHandler.post {
                                        try { localRec.destroy() } catch (_: Exception) {}
                                        onComplete(Result.success(false))
                                    }
                                }

                                override fun onError(error: Int) {
                                    Log.w(TAG, "triggerModelDownload failed ($bcp47): error=$error")
                                    mainHandler.post {
                                        try { localRec.destroy() } catch (_: Exception) {}
                                        onComplete(
                                            Result.failure(
                                                IllegalStateException("音声認識パック($bcp47)の取得に失敗しました (code=$error)。端末の音声入力設定からも追加できます。")
                                            )
                                        )
                                    }
                                }
                            }
                        )
                    } else {
                        rec.triggerModelDownload(intent)
                        mainHandler.postDelayed({
                            try { localRec.destroy() } catch (_: Exception) {}
                            onComplete(Result.success(false))
                        }, 600L)
                    }
                } catch (e: Exception) {
                    try { rec?.destroy() } catch (_: Exception) {}
                    mainHandler.post {
                        onComplete(Result.failure(e))
                    }
                }
            }
        }

        fun toBcp47LanguageTag(code: String): String {
            val clean = code.trim().lowercase()
            return when {
                clean.isBlank() || clean == SupportedLanguages.AUTO_CODE -> Locale.getDefault().toLanguageTag()
                clean == "ja" -> "ja-JP"
                clean == "en" -> "en-US"
                clean == "ko" -> "ko-KR"
                clean == "zh" || clean == "zh-hans" -> "zh-CN"
                clean == "zh-hant" -> "zh-TW"
                clean == "es" -> "es-ES"
                clean == "fr" -> "fr-FR"
                clean == "de" -> "de-DE"
                clean == "it" -> "it-IT"
                clean == "pt" -> "pt-BR"
                clean == "vi" -> "vi-VN"
                clean == "th" -> "th-TH"
                clean == "id" -> "id-ID"
                clean == "ru" -> "ru-RU"
                else -> code
            }
        }
    }
}
