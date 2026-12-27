package com.example.data.remote

import android.util.Log
import com.example.data.local.SubtitleSegmentEntity
import com.example.data.model.SupportedLanguages
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * On-device language identification and translation powered by Google ML Kit.
 * Works completely offline once the compact (~30 MB) language model packs are downloaded.
 */
class OnDeviceTranslationService {

    private val modelManager: RemoteModelManager by lazy { RemoteModelManager.getInstance() }
    private val languageIdentifier by lazy { LanguageIdentification.getClient() }
    private val translatorCache = mutableMapOf<Pair<String, String>, Translator>()
    private val cacheMutex = Mutex()

    suspend fun detectLanguageCode(text: String): String? {
        val cleaned = text.trim()
        if (cleaned.length < 3) return null
        return try {
            val tag = languageIdentifier.identifyLanguage(cleaned).awaitResult()
            if (tag.isBlank() || tag == "und") null else normalizeToAppCode(tag)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "On-device language ID failed", e)
            null
        }
    }

    suspend fun getDownloadedLanguageCodes(): Set<String> {
        val discovered = mutableSetOf<String>()
        var anySucceeded = false
        try {
            val models = modelManager.getDownloadedModels(TranslateRemoteModel::class.java).awaitResult()
            models.forEach { discovered.add(normalizeToAppCode(it.language)) }
            anySucceeded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "getDownloadedModels failed; falling back to per-model check", e)
        }

        // Cross-check popular languages individually because Play Services' list API can lag
        // right after download or omit newly fetched packs such as Korean.
        for (appCode in popularLanguageCodes) {
            val mlKitCode = toMlKitLanguageCode(appCode) ?: continue
            try {
                val model = TranslateRemoteModel.Builder(mlKitCode).build()
                val installed = modelManager.isModelDownloaded(model).awaitResult()
                anySucceeded = true
                if (installed) {
                    discovered.add(normalizeToAppCode(mlKitCode))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "isModelDownloaded failed for $appCode ($mlKitCode)", e)
            }
        }

        if (!anySucceeded) {
            throw IllegalStateException("オンデバイス翻訳パックの状態を取得できませんでした。")
        }
        return discovered
    }

    suspend fun isLanguageModelDownloaded(appLanguageCode: String): Boolean {
        val mlKitCode = toMlKitLanguageCode(appLanguageCode) ?: return false
        return try {
            val model = TranslateRemoteModel.Builder(mlKitCode).build()
            modelManager.isModelDownloaded(model).awaitResult()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "isLanguageModelDownloaded check failed for $appLanguageCode", e)
            false
        }
    }

    suspend fun downloadLanguageModel(appLanguageCode: String) {
        val mlKitCode = toMlKitLanguageCode(appLanguageCode)
            ?: throw IllegalArgumentException("この言語はオンデバイス翻訳パックに対応していません: $appLanguageCode")
        val model = TranslateRemoteModel.Builder(mlKitCode).build()
        val conditions = DownloadConditions.Builder().build()

        // Ensure download completes and confirm the model is genuinely present on device.
        modelManager.download(model, conditions).awaitResult()
        var confirmed = isLanguageModelDownloaded(appLanguageCode)
        if (!confirmed) {
            // Retry once through Translator's downloadModelIfNeeded path which forces Play Services sync.
            val fallbackTranslator = getOrCreateTranslator(TranslateLanguage.ENGLISH, mlKitCode)
            fallbackTranslator.downloadModelIfNeeded(conditions).awaitResult()
            confirmed = isLanguageModelDownloaded(appLanguageCode)
        }
        if (!confirmed) {
            throw IllegalStateException("翻訳パック（$appLanguageCode）の保存を確認できませんでした。ネットワーク接続と空き容量を確認して再試行してください。")
        }
    }

    suspend fun deleteLanguageModel(appLanguageCode: String) {
        val mlKitCode = toMlKitLanguageCode(appLanguageCode) ?: return
        cacheMutex.withLock {
            val toRemove = translatorCache.keys.filter { it.first == mlKitCode || it.second == mlKitCode }
            toRemove.forEach { key ->
                translatorCache.remove(key)?.close()
            }
        }
        val model = TranslateRemoteModel.Builder(mlKitCode).build()
        modelManager.deleteDownloadedModel(model).awaitResult()
    }

    suspend fun translateSingleLine(
        text: String,
        sourceLanguageCode: String,
        targetLanguageCode: String,
        allowModelDownload: Boolean = true
    ): Pair<String, String> {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return "" to ""

        val explicitMlKit = if (
            sourceLanguageCode.isBlank() || sourceLanguageCode == SupportedLanguages.AUTO_CODE
        ) {
            null
        } else {
            toMlKitLanguageCode(sourceLanguageCode)
        }
        val resolvedSourceAppCode = if (explicitMlKit != null) {
            normalizeToAppCode(explicitMlKit)
        } else {
            detectLanguageCode(cleaned) ?: "en"
        }

        val sourceMlKit = explicitMlKit
            ?: toMlKitLanguageCode(resolvedSourceAppCode)
            ?: return "" to resolvedSourceAppCode
        val targetMlKit = toMlKitLanguageCode(targetLanguageCode)
            ?: return "" to resolvedSourceAppCode

        if (sourceMlKit == targetMlKit) {
            return cleaned to resolvedSourceAppCode
        }

        val translator = getOrCreateTranslator(sourceMlKit, targetMlKit)
        if (allowModelDownload) {
            translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).awaitResult()
        }
        val translated = translator.translate(cleaned).awaitResult().trim()
        return translated to resolvedSourceAppCode
    }

    suspend fun translateSegments(
        segments: List<SubtitleSegmentEntity>,
        targetLanguageCode: String,
        sourceLanguageHint: String?,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): List<SubtitleSegmentEntity> {
        if (segments.isEmpty()) return emptyList()

        val targetMlKit = toMlKitLanguageCode(targetLanguageCode)
            ?: throw IllegalArgumentException("選択した翻訳先はオンデバイス翻訳に対応していません。")

        val resolvedSourceCode = when {
            !sourceLanguageHint.isNullOrBlank() && sourceLanguageHint != SupportedLanguages.AUTO_CODE -> {
                sourceLanguageHint
            }
            else -> {
                val sample = segments.take(5).joinToString(" ") { it.originalText }
                detectLanguageCode(sample) ?: "en"
            }
        }

        val sourceMlKit = toMlKitLanguageCode(resolvedSourceCode)
            ?: throw IllegalArgumentException("検出した言語 ($resolvedSourceCode) はオンデバイス翻訳に対応していません。")

        if (sourceMlKit == targetMlKit) {
            onProgress(segments.size, segments.size)
            return segments.map { it.copy(translatedText = it.originalText) }
        }

        val translator = getOrCreateTranslator(sourceMlKit, targetMlKit)
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).awaitResult()

        val updated = ArrayList<SubtitleSegmentEntity>(segments.size)
        segments.forEachIndexed { idx, seg ->
            val translated = if (seg.originalText.isBlank()) {
                ""
            } else {
                translator.translate(seg.originalText.trim()).awaitResult().trim()
            }
            updated.add(seg.copy(translatedText = translated.ifBlank { seg.translatedText }))
            onProgress(idx + 1, segments.size)
        }
        return updated
    }

    private suspend fun getOrCreateTranslator(sourceMlKit: String, targetMlKit: String): Translator {
        val key = sourceMlKit to targetMlKit
        return cacheMutex.withLock {
            translatorCache.getOrPut(key) {
                val options = TranslatorOptions.Builder()
                    .setSourceLanguage(sourceMlKit)
                    .setTargetLanguage(targetMlKit)
                    .build()
                Translation.getClient(options)
            }
        }
    }

    fun close() {
        translatorCache.values.forEach { translator ->
            try {
                translator.close()
            } catch (_: Exception) {
            }
        }
        translatorCache.clear()
        try {
            languageIdentifier.close()
        } catch (_: Exception) {
        }
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }

    companion object {
        private const val TAG = "OnDeviceTranslator"

        val popularLanguageCodes: List<String> = listOf(
            "ja", "en", "ko", "zh-Hans", "es", "fr", "de", "it", "pt", "vi", "th", "id", "ru"
        )

        fun toMlKitLanguageCode(appCode: String): String? {
            val normalized = appCode.trim().lowercase()
            return when {
                normalized.startsWith("ja") || normalized == "japanese" || normalized.contains("日本") ->
                    TranslateLanguage.JAPANESE
                normalized.startsWith("en") || normalized == "english" || normalized.contains("英") ->
                    TranslateLanguage.ENGLISH
                normalized.startsWith("ko") || normalized == "korean" || normalized.contains("韓国") ->
                    TranslateLanguage.KOREAN
                normalized.startsWith("zh") || normalized.contains("chinese") || normalized.contains("中国") ->
                    TranslateLanguage.CHINESE
                normalized.startsWith("es") || normalized == "spanish" || normalized.contains("スペイン") ->
                    TranslateLanguage.SPANISH
                normalized.startsWith("fr") || normalized == "french" || normalized.contains("フランス") ->
                    TranslateLanguage.FRENCH
                normalized.startsWith("de") || normalized == "german" || normalized.contains("ドイツ") ->
                    TranslateLanguage.GERMAN
                normalized.startsWith("it") || normalized == "italian" || normalized.contains("イタリア") ->
                    TranslateLanguage.ITALIAN
                normalized.startsWith("pt") || normalized == "portuguese" || normalized.contains("ポルトガル") ->
                    TranslateLanguage.PORTUGUESE
                normalized.startsWith("vi") || normalized == "vietnamese" || normalized.contains("ベトナム") ->
                    TranslateLanguage.VIETNAMESE
                normalized.startsWith("th") || normalized == "thai" || normalized.contains("タイ") ->
                    TranslateLanguage.THAI
                normalized.startsWith("id") || normalized == "indonesian" || normalized.contains("インドネシア") ->
                    TranslateLanguage.INDONESIAN
                normalized.startsWith("ru") || normalized == "russian" || normalized.contains("ロシア") ->
                    TranslateLanguage.RUSSIAN
                else -> TranslateLanguage.fromLanguageTag(normalized.substringBefore('-'))
            }
        }

        fun normalizeToAppCode(mlKitCode: String): String {
            val lower = mlKitCode.trim().lowercase()
            return when {
                lower == "zh" || lower.startsWith("zh-") -> "zh-Hans"
                lower == "kor" || lower.startsWith("ko") -> "ko"
                lower == "jpn" || lower.startsWith("ja") -> "ja"
                lower == "eng" || lower.startsWith("en") -> "en"
                else -> lower.substringBefore('-')
            }
        }
    }
}
