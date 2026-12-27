package com.example.data.remote

import android.util.Log
import com.example.data.local.SubtitleSegmentEntity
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
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "SubtitleTranslator"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val BATCH_SIZE = 25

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

/**
 * Translates timestamped subtitle segments into any target language via Firebase AI Logic.
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic failover to gemini-3.5-flash-lite (ThinkingLevel.MINIMAL).
 */
class TranslationService {

    private val translationSchema = Schema.obj(
        properties = mapOf(
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "index" to Schema.integer(description = "Matching segment index from input"),
                        "translated" to Schema.string(description = "Natural subtitle translation preserving tone and brevity")
                    )
                ),
                description = "Translated subtitle entries preserving input order and indices"
            )
        )
    )

    private fun translationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = translationSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = translationConfig(level),
            systemInstruction = content {
                text(
                    "You are an expert professional video subtitle translator. " +
                        "Translate each subtitle line naturally, accurately, and concisely so it fits cleanly on screen. " +
                        "Always preserve the exact numeric index for every item, maintain speaker tone, and return only valid JSON matching the schema."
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
            Log.w(TAG, "Primary translation model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary translation model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun translateSegments(
        segments: List<SubtitleSegmentEntity>,
        targetLanguageCode: String,
        sourceLanguageHint: String?,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): List<SubtitleSegmentEntity> {
        if (segments.isEmpty()) return emptyList()

        val targetLangName = SupportedLanguages.targetEnglishPromptName(targetLanguageCode)
        val sourceHintText = sourceLanguageHint
            ?.takeIf { it.isNotBlank() && it != SupportedLanguages.AUTO_CODE }
            ?.let { "Source language: $it." }
            ?: "Detect the source language automatically."

        val translatedById = mutableMapOf<Long, String>()
        val batches = segments.chunked(BATCH_SIZE)
        var completed = 0

        for (batch in batches) {
            val payloadArray = JSONArray()
            batch.forEachIndexed { localIdx, seg ->
                payloadArray.put(
                    JSONObject().apply {
                        put("index", localIdx)
                        put("text", seg.originalText)
                    }
                )
            }

            val prompt = """
                Translate the following video subtitle lines strictly into natural $targetLangName (ISO code: $targetLanguageCode).
                $sourceHintText
                Keep each line natural and concise for video subtitles.
                Never leave lines in the source language unless the source language is already $targetLangName.
                Return one entry for every input index.

                Input JSON:
                $payloadArray
            """.trimIndent()

            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                throw IllegalStateException("翻訳モデルから空のレスポンスが返されました。")
            }

            val root = JSONObject(jsonString)
            val items = root.getJSONArray("items")
            for (i in 0 until items.length()) {
                val obj = items.getJSONObject(i)
                val idx = obj.optInt("index", -1)
                val translated = obj.optString("translated", "").trim()
                if (idx in batch.indices && translated.isNotEmpty()) {
                    translatedById[batch[idx].id] = translated
                }
            }

            completed += batch.size
            onProgress(completed, segments.size)
        }

        return segments.map { seg ->
            seg.copy(translatedText = translatedById[seg.id] ?: seg.translatedText)
        }
    }

    private val liveTranslationModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                maxOutputTokens = 512
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content {
                text(
                    "You are a fast real-time live stream subtitle translator. " +
                        "Output ONLY the natural, concise translated subtitle line with no quotes, labels, explanations, or extra text."
                )
            }
        )
    }

    suspend fun translateSingleLine(
        text: String,
        targetLanguageCode: String,
        sourceLanguageHint: String?
    ): String {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return ""
        val targetLangName = SupportedLanguages.targetEnglishPromptName(targetLanguageCode)
        val sourceNote = sourceLanguageHint
            ?.takeIf { it.isNotBlank() && it != SupportedLanguages.AUTO_CODE }
            ?.let { "from $it " }
            .orEmpty()

        val prompt = "Translate ${sourceNote}into $targetLangName:\n$cleaned"
        return try {
            val response = withTimeout(12_000L) {
                liveTranslationModel.generateContent(prompt)
            }
            response.text?.trim().orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Live line translation failed", e)
            ""
        }
    }
}
