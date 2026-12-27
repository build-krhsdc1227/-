package com.example.data.remote

import android.util.Log
import com.example.data.model.SupportedLanguages
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File

private const val TAG = "GeminiTranscriber"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class TranscriptionSegmentResult(
    val startSeconds: Double,
    val endSeconds: Double,
    val text: String
)

data class TranscriptionResult(
    val detectedLanguage: String,
    val segments: List<TranscriptionSegmentResult>
)

/**
 * Transcribes extracted video audio into timestamped subtitle segments using Firebase AI Logic (Gemini).
 * Requires NO client-side API key (authenticated via Firebase App Check).
 */
class GeminiTranscriptionService {

    private val transcriptionSchema = Schema.obj(
        properties = mapOf(
            "detectedLanguage" to Schema.string(
                description = "Primary spoken language name or ISO code detected in the audio"
            ),
            "segments" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "startSeconds" to Schema.double(
                            description = "Segment start time in seconds from start of audio"
                        ),
                        "endSeconds" to Schema.double(
                            description = "Segment end time in seconds from start of audio"
                        ),
                        "text" to Schema.string(
                            description = "Exact verbatim spoken transcript text for this subtitle cue"
                        )
                    )
                ),
                description = "Ordered list of timestamped subtitle segments"
            )
        )
    )

    private fun transcriptionConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = transcriptionSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = transcriptionConfig(level),
            systemInstruction = content {
                text(
                    "You are an expert verbatim audio transcription engine for video subtitles. " +
                        "Listen carefully to the entire audio track and split all spoken speech into natural, concise subtitle cues " +
                        "with accurate startSeconds and endSeconds timestamps in ascending order. " +
                        "Do not translate the spoken words—transcribe in the original spoken language. " +
                        "Return only valid JSON matching the schema."
                )
            }
        )

    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary transcription model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary transcription model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun transcribe(
        audioFile: File,
        languageCode: String?,
        promptHint: String?
    ): TranscriptionResult {
        if (!audioFile.exists() || audioFile.length() == 0L) {
            throw IllegalArgumentException("抽出した音声ファイルが空です。")
        }

        if (audioFile.length() > MAX_INLINE_AUDIO_BYTES) {
            throw IllegalArgumentException(
                "音声ファイルサイズが上限（18MB）を超えています。短い動画をお試しください。"
            )
        }

        val mimeType = when (audioFile.extension.lowercase()) {
            "m4a", "mp4" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "webm" -> "audio/webm"
            else -> "audio/mp4"
        }

        val audioBytes = audioFile.readBytes()
        val languageInstruction = languageCode
            ?.takeIf { it.isNotBlank() && it != SupportedLanguages.AUTO_CODE }
            ?.let { "The spoken language is '$it'. Transcribe strictly in this language." }
            ?: "Detect the primary spoken language automatically and transcribe in that original language."

        val hintInstruction = promptHint
            ?.takeIf { it.isNotBlank() }
            ?.let { "Vocabulary / proper noun hints: $it" }
            .orEmpty()

        val prompt = content {
            inlineData(bytes = audioBytes, mimeType = mimeType)
            text(
                buildString {
                    appendLine("Transcribe this audio track into timestamped subtitle segments.")
                    appendLine(languageInstruction)
                    if (hintInstruction.isNotEmpty()) {
                        appendLine(hintInstruction)
                    }
                    appendLine("Ensure startSeconds < endSeconds for every cue and keep cues readable (1–2 short lines each).")
                }
            )
        }

        val jsonString = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Geminiから空のレスポンスが返されました。")
        }

        val root = JSONObject(jsonString)
        val detectedLanguage = root.optString("detectedLanguage", "").trim()
        val segmentsArray = root.optJSONArray("segments")
        val segments = mutableListOf<TranscriptionSegmentResult>()

        if (segmentsArray != null) {
            for (i in 0 until segmentsArray.length()) {
                val obj = segmentsArray.optJSONObject(i) ?: continue
                val text = obj.optString("text", "").trim()
                if (text.isEmpty()) continue
                val startSec = obj.optDouble("startSeconds", 0.0).coerceAtLeast(0.0)
                val endSec = obj.optDouble("endSeconds", startSec + 1.5).coerceAtLeast(startSec + 0.5)
                segments.add(
                    TranscriptionSegmentResult(
                        startSeconds = startSec,
                        endSeconds = endSec,
                        text = text
                    )
                )
            }
        }

        return TranscriptionResult(
            detectedLanguage = detectedLanguage,
            segments = segments
        )
    }

    data class LiveChunkResult(
        val hasSpeech: Boolean,
        val original: String,
        val translated: String,
        val detectedLanguage: String
    )

    private val liveChunkSchema = Schema.obj(
        properties = mapOf(
            "hasSpeech" to Schema.boolean(description = "True only if clear human speech is audible"),
            "detectedLanguage" to Schema.string(description = "Spoken language detected"),
            "original" to Schema.string(description = "Verbatim spoken transcript in original language"),
            "translated" to Schema.string(description = "Natural, concise subtitle translation into target language")
        )
    )

    private val liveChunkModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = liveChunkSchema
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content {
                text(
                    "You are a fast real-time live stream subtitle transcriber and translator. " +
                        "Listen to the short audio clip. If there is only silence, background noise, or music without clear speech, set hasSpeech=false and empty strings. " +
                        "Otherwise set hasSpeech=true, transcribe verbatim in the spoken language into 'original', " +
                        "and ALWAYS translate the full meaning naturally and concisely into the requested target language in 'translated'. " +
                        "Never leave 'translated' in the source language unless the source language is already the target language."
                )
            }
        )
    }

    suspend fun transcribeAndTranslateLiveChunk(
        wavBytes: ByteArray,
        sourceLanguageCode: String?,
        targetLanguageCode: String,
        promptHint: String?,
        transcriptionOnly: Boolean = false
    ): LiveChunkResult {
        val targetLangName = SupportedLanguages.targetEnglishPromptName(targetLanguageCode)
        val sourceNote = sourceLanguageCode
            ?.takeIf { it.isNotBlank() && it != SupportedLanguages.AUTO_CODE }
            ?.let { "Expected spoken language: $it." }
            ?: "Detect the spoken language automatically."
        val hintNote = promptHint
            ?.takeIf { it.isNotBlank() }
            ?.let { "Vocabulary hints: $it" }
            .orEmpty()

        val prompt = content {
            inlineData(bytes = wavBytes, mimeType = "audio/wav")
            text(
                buildString {
                    appendLine("Transcribe this live video audio clip into 'original'.")
                    if (transcriptionOnly) {
                        appendLine("TRANSCRIPTION ONLY MODE: Do NOT translate. Set 'translated' to an empty string \"\".")
                    } else {
                        appendLine("IMPORTANT: Translate 'original' strictly into natural $targetLangName (ISO code: $targetLanguageCode) and write ONLY $targetLangName in the 'translated' field.")
                    }
                    appendLine(sourceNote)
                    if (hintNote.isNotEmpty()) appendLine(hintNote)
                }
            )
        }

        val jsonString = withTimeout(18_000L) {
            val buffer = StringBuilder()
            liveChunkModel.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            return LiveChunkResult(false, "", "", "")
        }

        val root = JSONObject(jsonString)
        val hasSpeech = root.optBoolean("hasSpeech", false)
        val original = root.optString("original", "").trim()
        val translated = if (transcriptionOnly) "" else root.optString("translated", "").trim()
        val detected = root.optString("detectedLanguage", "").trim()

        if (!hasSpeech || original.isEmpty()) {
            return LiveChunkResult(false, "", "", detected)
        }
        return LiveChunkResult(
            hasSpeech = true,
            original = original,
            translated = translated,
            detectedLanguage = detected
        )
    }

    companion object {
        const val MAX_INLINE_AUDIO_BYTES = 18L * 1024L * 1024L
    }
}
