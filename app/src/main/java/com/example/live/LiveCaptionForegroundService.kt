package com.example.live

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import com.example.MainActivity
import com.example.R
import com.example.data.remote.GeminiTranscriptionService
import com.example.data.remote.OnDeviceTranslationService
import com.example.data.remote.WavEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

class LiveCaptionForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val geminiService = GeminiTranscriptionService()
    private val onDeviceTranslator = OnDeviceTranslationService()
    private val entryIdCounter = AtomicLong(1L)

    private var mediaProjection: MediaProjection? = null
    private var audioRecord: AudioRecord? = null
    private var speechEngine: OnDeviceSpeechEngine? = null
    private var pipeWriteStream: ParcelFileDescriptor.AutoCloseOutputStream? = null
    private var captureJob: Job? = null
    private var sessionStartMs: Long = 0L

    private var sourceLanguage: String = "auto"
    private var targetLanguage: String = "ja"
    private var promptHint: String = ""
    private var activeEngine: LiveAiEngine = LiveAiEngine.CLOUD_GEMINI
    private var overlayFontSizeSp: Float = 15f

    private lateinit var overlayWindow: LiveCaptionOverlayWindow

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.i(TAG, "MediaProjection stopped by system")
            stopCaptureAndSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        overlayWindow = LiveCaptionOverlayWindow(
            context = this,
            onStopRequested = { stopCaptureAndSelf() },
            onHideRequested = {
                overlayWindow.hide()
                LiveCaptionSessionManager.updateOverlayEnabled(false)
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP) {
            stopCaptureAndSelf()
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_SHOW_OVERLAY -> {
                overlayFontSizeSp = intent.getFloatExtra(EXTRA_FONT_SIZE_SP, overlayFontSizeSp)
                LiveCaptionSessionManager.updateOverlayEnabled(true)
                overlayWindow.show(LiveCaptionSessionManager.state.value, overlayFontSizeSp)
                return START_NOT_STICKY
            }
            ACTION_HIDE_OVERLAY -> {
                overlayWindow.hide()
                LiveCaptionSessionManager.updateOverlayEnabled(false)
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_OVERLAY -> {
                if (overlayWindow.isShowing) {
                    overlayWindow.hide()
                    LiveCaptionSessionManager.updateOverlayEnabled(false)
                } else {
                    LiveCaptionSessionManager.updateOverlayEnabled(true)
                    overlayWindow.show(LiveCaptionSessionManager.state.value, overlayFontSizeSp)
                }
                return START_NOT_STICKY
            }
        }

        val engineName = intent.getStringExtra(EXTRA_ENGINE) ?: LiveAiEngine.CLOUD_GEMINI.name
        activeEngine = try {
            LiveAiEngine.valueOf(engineName)
        } catch (_: Exception) {
            LiveAiEngine.CLOUD_GEMINI
        }

        val modeName = intent.getStringExtra(EXTRA_MODE) ?: LiveCaptureMode.MICROPHONE.name
        val mode = try {
            LiveCaptureMode.valueOf(modeName)
        } catch (_: Exception) {
            LiveCaptureMode.MICROPHONE
        }

        sourceLanguage = intent.getStringExtra(EXTRA_SOURCE_LANG) ?: "auto"
        targetLanguage = intent.getStringExtra(EXTRA_TARGET_LANG) ?: "ja"
        promptHint = intent.getStringExtra(EXTRA_PROMPT_HINT).orEmpty()
        overlayFontSizeSp = intent.getFloatExtra(EXTRA_FONT_SIZE_SP, 15f)
        val showOverlay = intent.getBooleanExtra(EXTRA_SHOW_OVERLAY, true)
        val transcriptionOnly = intent.getBooleanExtra(EXTRA_TRANSCRIPTION_ONLY, false)

        val initialNotif = buildNotification(
            title = getString(R.string.live_notif_title),
            content = getString(R.string.live_notif_waiting)
        )

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (mode == LiveCaptureMode.INTERNAL_AUDIO) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }
            }
        } else {
            0
        }

        // Must call startForeground BEFORE obtaining MediaProjection on Android 14+.
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, initialNotif, fgsType)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to enter foreground", e)
            LiveCaptionSessionManager.reportError(
                e.localizedMessage ?: "フォアグラウンドサービスの開始に失敗しました。"
            )
            stopSelf()
            return START_NOT_STICKY
        }

        stopPreviousCapture()
        sessionStartMs = System.currentTimeMillis()
        LiveCaptionSessionManager.onSessionStarted(
            mode = mode,
            engine = activeEngine,
            sourceLanguage = sourceLanguage,
            targetLanguage = targetLanguage,
            transcriptionOnly = transcriptionOnly
        )
        LiveCaptionSessionManager.updateOverlayEnabled(showOverlay)

        if (showOverlay) {
            overlayWindow.show(LiveCaptionSessionManager.state.value, overlayFontSizeSp)
        } else {
            overlayWindow.hide()
        }

        if (activeEngine == LiveAiEngine.ON_DEVICE) {
            if (mode == LiveCaptureMode.INTERNAL_AUDIO) {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = IntentCompat.getParcelableExtra(
                    intent,
                    EXTRA_RESULT_DATA,
                    Intent::class.java
                )
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    LiveCaptionSessionManager.reportError(
                        "オンデバイスAIの内部音声キャプチャはAndroid 13以降で利用できます。ハイブリッドまたはGeminiクラウドをお試しください。"
                    )
                    stopCaptureAndSelf()
                    return START_NOT_STICKY
                }
                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    LiveCaptionSessionManager.reportError("画面/音声共有の許可が得られませんでした。")
                    stopCaptureAndSelf()
                    return START_NOT_STICKY
                }
                startOnDeviceInternalAudioCapture(resultCode, resultData)
            } else {
                startOnDeviceSpeechCapture()
            }
            return START_NOT_STICKY
        }

        if (mode == LiveCaptureMode.INTERNAL_AUDIO) {
            val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            val resultData = IntentCompat.getParcelableExtra(
                intent,
                EXTRA_RESULT_DATA,
                Intent::class.java
            )
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                LiveCaptionSessionManager.reportError(
                    "内部音声キャプチャはAndroid 10以上で利用できます。マイク集音モードをお試しください。"
                )
                stopCaptureAndSelf()
                return START_NOT_STICKY
            }
            if (resultCode != Activity.RESULT_OK || resultData == null) {
                LiveCaptionSessionManager.reportError("画面/音声共有の許可が得られませんでした。")
                stopCaptureAndSelf()
                return START_NOT_STICKY
            }
            startInternalAudioCapture(resultCode, resultData)
        } else {
            startMicrophoneCapture()
        }

        return START_NOT_STICKY
    }

    private fun createOnDeviceSpeechEngine(): OnDeviceSpeechEngine = OnDeviceSpeechEngine(
        context = this,
        onPartialText = { partial ->
            LiveCaptionSessionManager.updatePartialText(partial)
            overlayWindow.update(LiveCaptionSessionManager.state.value)
        },
        onFinalText = { finalText ->
            val nowElapsed = (System.currentTimeMillis() - sessionStartMs).coerceAtLeast(0L)
            serviceScope.launch {
                handleOnDeviceTranscript(finalText, nowElapsed)
            }
        },
        onRmsNormalized = { level ->
            val nowElapsed = (System.currentTimeMillis() - sessionStartMs).coerceAtLeast(0L)
            LiveCaptionSessionManager.updateAudioLevel(level, nowElapsed)
        },
        onErrorMessage = { msg ->
            LiveCaptionSessionManager.reportError(msg)
            overlayWindow.update(LiveCaptionSessionManager.state.value)
        }
    )

    private fun startOnDeviceSpeechCapture() {
        val engine = createOnDeviceSpeechEngine()
        speechEngine = engine
        engine.start(sourceLanguage)
    }

    @SuppressLint("MissingPermission")
    private fun startOnDeviceInternalAudioCapture(resultCode: Int, resultData: Intent) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        try {
            val projectionManager =
                getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = projectionManager.getMediaProjection(resultCode, resultData)
                ?: throw IllegalStateException("MediaProjectionの初期化に失敗しました。")
            projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
            mediaProjection = projection

            val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            val audioFormat = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(WavEncoder.SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()

            val minBuf = AudioRecord.getMinBufferSize(
                WavEncoder.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(8192)

            val recorder = AudioRecord.Builder()
                .setAudioFormat(audioFormat)
                .setBufferSizeInBytes(minBuf * 2)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .build()

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                throw IllegalStateException("内部音声レコーダーを初期化できませんでした。")
            }

            val pipe = ParcelFileDescriptor.createReliablePipe()
            val readPfd = pipe[0]
            val writeStream = ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])
            pipeWriteStream = writeStream
            audioRecord = recorder

            val engine = createOnDeviceSpeechEngine()
            speechEngine = engine
            engine.startWithAudioPipe(sourceLanguage, readPfd)

            recorder.startRecording()

            val readBuffer = ByteArray(3200)
            var consecutiveSilentFrames = 0
            captureJob = serviceScope.launch {
                try {
                    while (isActive) {
                        val read = recorder.read(readBuffer, 0, readBuffer.size)
                        if (read <= 0) continue

                        val nowElapsed = (System.currentTimeMillis() - sessionStartMs).coerceAtLeast(0L)
                        val rms = WavEncoder.computeRmsNormalized(readBuffer, read)
                        LiveCaptionSessionManager.updateAudioLevel(rms, nowElapsed)

                        if (rms < SILENCE_RMS_THRESHOLD) {
                            consecutiveSilentFrames++
                            if (consecutiveSilentFrames >= 35) {
                                consecutiveSilentFrames = 0
                                LiveCaptionSessionManager.recordSilentChunk()
                                overlayWindow.update(LiveCaptionSessionManager.state.value)
                            }
                        } else {
                            consecutiveSilentFrames = 0
                        }

                        writeStream.write(readBuffer, 0, read)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Internal audio pipe closed or write failed", e)
                } finally {
                    try {
                        writeStream.close()
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "On-device internal audio capture failed", e)
            LiveCaptionSessionManager.reportError(
                e.localizedMessage ?: "オンデバイス内部音声の開始に失敗しました。ハイブリッドモードをお試しください。"
            )
            stopCaptureAndSelf()
        }
    }

    private suspend fun handleOnDeviceTranscript(originalText: String, endMs: Long) {
        val currentState = LiveCaptionSessionManager.state.value
        if (currentState.transcriptionOnly) {
            val entry = LiveTranscriptEntry(
                id = entryIdCounter.getAndIncrement(),
                startMs = (endMs - 2200L).coerceAtLeast(0L),
                endMs = endMs.coerceAtLeast(500L),
                originalText = originalText,
                translatedText = "",
                detectedLanguage = currentState.sourceLanguage.takeUnless { it == "auto" }.orEmpty()
            )
            LiveCaptionSessionManager.addEntry(entry)
            overlayWindow.update(LiveCaptionSessionManager.state.value)
            updateNotification(original = originalText, translated = "")
            LiveCaptionSessionManager.markProcessing(false, "オンデバイスAI文字起こし中（翻訳なし）")
            return
        }
        try {
            val currentSource = currentState.sourceLanguage
            val currentTarget = currentState.targetLanguage
            LiveCaptionSessionManager.markProcessing(true, "ML Kitで端末内翻訳中…")
            val (translated, detectedLang) = onDeviceTranslator.translateSingleLine(
                text = originalText,
                sourceLanguageCode = currentSource,
                targetLanguageCode = currentTarget,
                allowModelDownload = true
            )
            val entry = LiveTranscriptEntry(
                id = entryIdCounter.getAndIncrement(),
                startMs = (endMs - 2200L).coerceAtLeast(0L),
                endMs = endMs.coerceAtLeast(500L),
                originalText = originalText,
                translatedText = translated,
                detectedLanguage = detectedLang
            )
            LiveCaptionSessionManager.addEntry(entry)
            overlayWindow.update(LiveCaptionSessionManager.state.value)
            updateNotification(original = originalText, translated = translated)
            LiveCaptionSessionManager.markProcessing(false, "オンデバイスAI文字起こし中")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "On-device translation failed, keeping transcript", e)
            val entry = LiveTranscriptEntry(
                id = entryIdCounter.getAndIncrement(),
                startMs = (endMs - 2200L).coerceAtLeast(0L),
                endMs = endMs.coerceAtLeast(500L),
                originalText = originalText,
                translatedText = "",
                detectedLanguage = ""
            )
            LiveCaptionSessionManager.addEntry(entry)
            LiveCaptionSessionManager.reportError(
                "端末内翻訳パックの取得または翻訳に失敗しました: ${e.localizedMessage ?: "オフライン状態を確認してください"}"
            )
            overlayWindow.update(LiveCaptionSessionManager.state.value)
            updateNotification(original = originalText, translated = "")
        }
    }

    @SuppressLint("MissingPermission")
    private fun startInternalAudioCapture(resultCode: Int, resultData: Intent) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        try {
            val projectionManager =
                getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = projectionManager.getMediaProjection(resultCode, resultData)
                ?: throw IllegalStateException("MediaProjectionの初期化に失敗しました。")
            projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
            mediaProjection = projection

            val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            val audioFormat = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(WavEncoder.SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()

            val minBuf = AudioRecord.getMinBufferSize(
                WavEncoder.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(8192)

            val recorder = AudioRecord.Builder()
                .setAudioFormat(audioFormat)
                .setBufferSizeInBytes(minBuf * 2)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .build()

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                throw IllegalStateException("内部音声レコーダーを初期化できませんでした。")
            }

            audioRecord = recorder
            recorder.startRecording()
            launchCaptureLoop(recorder)
        } catch (e: Exception) {
            Log.e(TAG, "Internal audio capture failed", e)
            LiveCaptionSessionManager.reportError(
                e.localizedMessage ?: "内部音声の取得に失敗しました。マイク集音モードをお試しください。"
            )
            stopCaptureAndSelf()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startMicrophoneCapture() {
        try {
            val minBuf = AudioRecord.getMinBufferSize(
                WavEncoder.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(8192)

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                WavEncoder.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                throw IllegalStateException("マイクを初期化できませんでした。")
            }

            audioRecord = recorder
            recorder.startRecording()
            launchCaptureLoop(recorder)
        } catch (e: Exception) {
            Log.e(TAG, "Microphone capture failed", e)
            LiveCaptionSessionManager.reportError(
                e.localizedMessage ?: "マイク集音の開始に失敗しました。"
            )
            stopCaptureAndSelf()
        }
    }

    private fun launchCaptureLoop(recorder: AudioRecord) {
        val bytesPerSecond = WavEncoder.SAMPLE_RATE * 2
        val readBuffer = ByteArray(3200) // ~100ms frame
        val chunkFrames = mutableListOf<ByteArray>()
        var chunkBytes = 0
        var chunkStartMs = 0L
        var peakRmsInChunk = 0f
        var trailingSilentFrames = 0

        captureJob = serviceScope.launch {
            while (isActive) {
                val read = recorder.read(readBuffer, 0, readBuffer.size)
                if (read <= 0) continue

                val nowElapsed = (System.currentTimeMillis() - sessionStartMs).coerceAtLeast(0L)
                val rms = WavEncoder.computeRmsNormalized(readBuffer, read)
                LiveCaptionSessionManager.updateAudioLevel(rms, nowElapsed)

                if (chunkFrames.isEmpty()) {
                    chunkStartMs = nowElapsed
                }
                chunkFrames.add(readBuffer.copyOf(read))
                chunkBytes += read
                if (rms > peakRmsInChunk) {
                    peakRmsInChunk = rms
                }

                if (rms < SILENCE_RMS_THRESHOLD) {
                    trailingSilentFrames++
                } else {
                    trailingSilentFrames = 0
                }

                val chunkDurationMs = (chunkBytes * 1000L) / bytesPerSecond
                val shouldFlush = chunkDurationMs >= MAX_CHUNK_MS ||
                    (chunkDurationMs >= MIN_CHUNK_MS && trailingSilentFrames >= PAUSE_FRAMES_TO_FLUSH)

                if (shouldFlush) {
                    val pcmData = WavEncoder.concatenateChunks(chunkFrames)
                    val endMs = nowElapsed
                    val startMs = chunkStartMs
                    val hadSpeech = peakRmsInChunk >= SILENCE_RMS_THRESHOLD

                    chunkFrames.clear()
                    chunkBytes = 0
                    peakRmsInChunk = 0f
                    trailingSilentFrames = 0

                    if (!hadSpeech) {
                        LiveCaptionSessionManager.recordSilentChunk()
                        overlayWindow.update(LiveCaptionSessionManager.state.value)
                        continue
                    }

                    // Process audio chunk asynchronously so capture never drops frames.
                    launch {
                        processAudioChunkWithGemini(pcmData, startMs, endMs)
                    }
                }
            }
        }
    }

    private suspend fun processAudioChunkWithGemini(pcmData: ByteArray, startMs: Long, endMs: Long) {
        try {
            val currentState = LiveCaptionSessionManager.state.value
            val transcriptionOnlyNow = currentState.transcriptionOnly
            val wavBytes = WavEncoder.encodePcmToWavBytes(pcmData)
            LiveCaptionSessionManager.markProcessing(
                true,
                when {
                    transcriptionOnlyNow -> "Geminiで文字起こし中…"
                    activeEngine == LiveAiEngine.HYBRID -> "Gemini認識＋ML Kit端末内翻訳中…"
                    else -> "Geminiで文字起こし＆翻訳中…"
                }
            )

            val currentTarget = currentState.targetLanguage
            val currentSource = currentState.sourceLanguage

            val result = geminiService.transcribeAndTranslateLiveChunk(
                wavBytes = wavBytes,
                sourceLanguageCode = currentSource,
                targetLanguageCode = currentTarget,
                promptHint = promptHint,
                transcriptionOnly = transcriptionOnlyNow
            )

            if (!result.hasSpeech || result.original.isBlank()) {
                LiveCaptionSessionManager.markProcessing(false, "音声を待機中…")
                return
            }

            val finalTranslated = when {
                transcriptionOnlyNow -> ""
                activeEngine == LiveAiEngine.HYBRID -> {
                    try {
                        val (mlTranslated, _) = onDeviceTranslator.translateSingleLine(
                            text = result.original,
                            sourceLanguageCode = result.detectedLanguage.ifBlank { currentSource },
                            targetLanguageCode = currentTarget,
                            allowModelDownload = true
                        )
                        mlTranslated.ifBlank { result.translated }
                    } catch (e: Exception) {
                        Log.w(TAG, "Hybrid ML Kit fallback to Gemini translation", e)
                        result.translated
                    }
                }
                else -> result.translated
            }

            val entry = LiveTranscriptEntry(
                id = entryIdCounter.getAndIncrement(),
                startMs = startMs,
                endMs = endMs.coerceAtLeast(startMs + 500L),
                originalText = result.original,
                translatedText = finalTranslated,
                detectedLanguage = result.detectedLanguage
            )
            LiveCaptionSessionManager.addEntry(entry)
            overlayWindow.update(LiveCaptionSessionManager.state.value)
            updateNotification(original = result.original, translated = finalTranslated)
            LiveCaptionSessionManager.markProcessing(
                false,
                when {
                    transcriptionOnlyNow -> "文字起こし中（翻訳なし）"
                    activeEngine == LiveAiEngine.HYBRID -> "ハイブリッド文字起こし中"
                    else -> "Geminiリアルタイム文字起こし中"
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini live chunk error", e)
            LiveCaptionSessionManager.reportError(
                e.localizedMessage ?: "ライブ文字起こしでエラーが発生しました。"
            )
            overlayWindow.update(LiveCaptionSessionManager.state.value)
        }
    }

    private fun stopPreviousCapture() {
        captureJob?.cancel()
        captureJob = null
        try {
            pipeWriteStream?.close()
        } catch (_: Exception) {
        }
        pipeWriteStream = null
        speechEngine?.stop()
        speechEngine = null
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null
        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
    }

    private fun stopCaptureAndSelf() {
        stopPreviousCapture()
        overlayWindow.hide()
        LiveCaptionSessionManager.onSessionStopped()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopPreviousCapture()
        overlayWindow.hide()
        onDeviceTranslator.close()
        LiveCaptionSessionManager.onSessionStopped()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.live_notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.live_notif_channel_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(original: String, translated: String) {
        val content = if (translated.isNotBlank()) translated else original
        val expanded = if (translated.isNotBlank()) "$original\n$translated" else original
        val notif = buildNotification(
            title = getString(R.string.live_notif_title),
            content = content,
            expandedText = expanded
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notif)
    }

    private fun buildNotification(
        title: String,
        content: String,
        expandedText: String = content
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleOverlayIntent = Intent(this, LiveCaptionForegroundService::class.java).apply {
            action = ACTION_TOGGLE_OVERLAY
        }
        val toggleOverlayPending = PendingIntent.getService(
            this,
            2,
            toggleOverlayIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, LiveCaptionForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, getString(R.string.live_notif_overlay_toggle), toggleOverlayPending)
            .addAction(0, getString(R.string.live_notif_stop), stopPending)
            .build()
    }

    companion object {
        private const val TAG = "LiveCaptionService"
        private const val CHANNEL_ID = "jimaku_live_captions"
        private const val NOTIFICATION_ID = 4201

        private const val SILENCE_RMS_THRESHOLD = 0.035f
        private const val MIN_CHUNK_MS = 2800L
        private const val MAX_CHUNK_MS = 4500L
        private const val PAUSE_FRAMES_TO_FLUSH = 4

        const val ACTION_START = "com.example.live.ACTION_START"
        const val ACTION_STOP = "com.example.live.ACTION_STOP"
        const val ACTION_SHOW_OVERLAY = "com.example.live.ACTION_SHOW_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "com.example.live.ACTION_HIDE_OVERLAY"
        const val ACTION_TOGGLE_OVERLAY = "com.example.live.ACTION_TOGGLE_OVERLAY"

        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_ENGINE = "extra_engine"
        const val EXTRA_SOURCE_LANG = "extra_source_lang"
        const val EXTRA_TARGET_LANG = "extra_target_lang"
        const val EXTRA_PROMPT_HINT = "extra_prompt_hint"
        const val EXTRA_SHOW_OVERLAY = "extra_show_overlay"
        const val EXTRA_FONT_SIZE_SP = "extra_font_size_sp"
        const val EXTRA_TRANSCRIPTION_ONLY = "extra_transcription_only"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        fun stop(context: Context) {
            val intent = Intent(context, LiveCaptionForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun setOverlayVisible(context: Context, visible: Boolean, fontSizeSp: Float) {
            val intent = Intent(context, LiveCaptionForegroundService::class.java).apply {
                action = if (visible) ACTION_SHOW_OVERLAY else ACTION_HIDE_OVERLAY
                putExtra(EXTRA_FONT_SIZE_SP, fontSizeSp)
            }
            context.startService(intent)
        }
    }
}
