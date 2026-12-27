package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.example.data.local.JimakuDao
import com.example.data.local.ProjectSummary
import com.example.data.local.ProjectWithSegments
import com.example.data.local.SubtitleSegmentEntity
import com.example.data.local.VideoProjectEntity
import com.example.data.model.ExportFormat
import com.example.data.model.ExportLanguageMode
import com.example.data.model.ProjectStatus
import com.example.data.model.SubtitleFormatter
import com.example.data.remote.AudioExtractor
import com.example.data.remote.GeminiTranscriptionService
import com.example.data.remote.OnDeviceTranslationService
import com.example.data.remote.TranslationService
import com.example.live.LiveTranscriptEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class TranscriptionRepository(
    private val context: Context,
    private val dao: JimakuDao,
    private val audioExtractor: AudioExtractor,
    private val transcriptionService: GeminiTranscriptionService,
    private val translationService: TranslationService,
    private val onDeviceTranslationService: OnDeviceTranslationService
) {

    fun observeProjectSummaries(): Flow<List<ProjectSummary>> =
        dao.observeProjectSummaries()

    fun observeProjectWithSegments(projectId: Long): Flow<ProjectWithSegments?> =
        dao.observeProjectWithSegments(projectId)

    suspend fun createProjectFromVideo(
        uri: Uri,
        defaultSourceLanguage: String,
        defaultTargetLanguage: String
    ): Long {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Photo Picker URIs may not grant persistable permission; temporary grant still works in session.
        } catch (_: Exception) {
        }

        val metadata = audioExtractor.readVideoMetadata(uri)
        val project = VideoProjectEntity(
            title = metadata.displayName,
            videoUri = uri.toString(),
            durationMs = metadata.durationMs,
            sourceLanguage = defaultSourceLanguage,
            targetLanguage = defaultTargetLanguage,
            thumbnailPath = metadata.thumbnailPath,
            fileSizeBytes = metadata.fileSizeBytes,
            status = ProjectStatus.READY
        )
        return dao.insertProject(project)
    }

    suspend fun transcribeProjectWithGemini(
        projectId: Long,
        sourceLanguage: String,
        promptHint: String,
        onStageChanged: (String) -> Unit
    ): Int {
        val project = dao.getProjectById(projectId)
            ?: throw IllegalStateException("プロジェクトが見つかりません。")

        onStageChanged("extracting")
        val audioFile = audioExtractor.extractAudioToM4a(Uri.parse(project.videoUri))
        try {
            onStageChanged("transcribing")
            val response = transcriptionService.transcribe(
                audioFile = audioFile,
                languageCode = sourceLanguage,
                promptHint = promptHint
            )

            val mappedSegments = response.segments.mapIndexedNotNull { idx, dto ->
                val text = dto.text.trim()
                if (text.isEmpty()) return@mapIndexedNotNull null
                val startMs = (dto.startSeconds * 1000.0).toLong().coerceAtLeast(0L)
                val endMs = (dto.endSeconds * 1000.0).toLong().coerceAtLeast(startMs + 500L)
                SubtitleSegmentEntity(
                    projectId = projectId,
                    segmentIndex = idx,
                    startMs = startMs,
                    endMs = endMs,
                    originalText = text
                )
            }

            if (mappedSegments.isEmpty()) {
                throw IllegalStateException("音声から文字起こしできる発話が検出されませんでした。")
            }

            val updatedProject = project.copy(sourceLanguage = sourceLanguage)
            dao.updateProject(updatedProject)
            dao.replaceSegmentsForProject(
                projectId = projectId,
                segments = mappedSegments,
                detectedLanguage = response.detectedLanguage,
                status = ProjectStatus.TRANSCRIBED
            )
            return mappedSegments.size
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini transcription timed out", e)
            throw IllegalStateException("文字起こしがタイムアウトしました。通信環境を確認して再試行してください。")
        } catch (e: CancellationException) {
            throw e
        } finally {
            try {
                if (audioFile.exists()) audioFile.delete()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun translateProjectSubtitles(
        projectId: Long,
        targetLanguage: String,
        useOnDevice: Boolean = false,
        onProgress: (completed: Int, total: Int) -> Unit
    ) {
        val project = dao.getProjectById(projectId)
            ?: throw IllegalStateException("プロジェクトが見つかりません。")
        val segments = dao.getSegmentsForProject(projectId)
        if (segments.isEmpty()) {
            throw IllegalStateException("先にGeminiで字幕を生成してください。")
        }

        val sourceHint = project.detectedLanguage.ifBlank { project.sourceLanguage }
        try {
            val translated = if (useOnDevice) {
                onDeviceTranslationService.translateSegments(
                    segments = segments,
                    targetLanguageCode = targetLanguage,
                    sourceLanguageHint = sourceHint,
                    onProgress = onProgress
                )
            } else {
                translationService.translateSegments(
                    segments = segments,
                    targetLanguageCode = targetLanguage,
                    sourceLanguageHint = sourceHint,
                    onProgress = onProgress
                )
            }
            dao.saveTranslations(
                projectId = projectId,
                updatedSegments = translated,
                targetLanguage = targetLanguage,
                status = ProjectStatus.TRANSLATED
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Translation timed out", e)
            throw IllegalStateException("翻訳がタイムアウトしました。通信環境を確認して再試行してください。")
        } catch (e: CancellationException) {
            throw e
        }
    }

    suspend fun getDownloadedOnDeviceModels(): Set<String> =
        onDeviceTranslationService.getDownloadedLanguageCodes()

    suspend fun downloadOnDeviceModel(languageCode: String) =
        onDeviceTranslationService.downloadLanguageModel(languageCode)

    suspend fun deleteOnDeviceModel(languageCode: String) =
        onDeviceTranslationService.deleteLanguageModel(languageCode)

    suspend fun updateSegment(segment: SubtitleSegmentEntity) {
        dao.updateSegment(segment)
        dao.getProjectById(segment.projectId)?.let { project ->
            val segments = dao.getSegmentsForProject(segment.projectId)
            val hasTranslations = segments.any { it.translatedText.isNotBlank() }
            dao.updateProject(
                project.copy(
                    status = when {
                        hasTranslations -> ProjectStatus.TRANSLATED
                        segments.isNotEmpty() -> ProjectStatus.TRANSCRIBED
                        else -> ProjectStatus.READY
                    },
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun addSegment(
        projectId: Long,
        startMs: Long,
        endMs: Long,
        originalText: String,
        translatedText: String
    ) {
        val existing = dao.getSegmentsForProject(projectId)
        val segment = SubtitleSegmentEntity(
            projectId = projectId,
            segmentIndex = existing.size,
            startMs = startMs.coerceAtLeast(0L),
            endMs = endMs.coerceAtLeast(startMs + 500L),
            originalText = originalText.trim(),
            translatedText = translatedText.trim()
        )
        dao.insertSegment(segment)
        dao.getProjectById(projectId)?.let { project ->
            dao.updateProject(
                project.copy(
                    status = if (translatedText.isNotBlank()) ProjectStatus.TRANSLATED else ProjectStatus.TRANSCRIBED,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun deleteSegment(segmentId: Long) {
        dao.deleteSegmentById(segmentId)
    }

    suspend fun renameProject(projectId: Long, newTitle: String) {
        val project = dao.getProjectById(projectId) ?: return
        val cleaned = newTitle.trim()
        if (cleaned.isNotEmpty()) {
            dao.updateProject(project.copy(title = cleaned, updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun deleteProject(projectId: Long) {
        val project = dao.getProjectById(projectId)
        dao.deleteProjectById(projectId)
        if (project != null && project.thumbnailPath.isNotBlank()) {
            try {
                File(project.thumbnailPath).delete()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun updateProjectLanguages(
        projectId: Long,
        sourceLanguage: String,
        targetLanguage: String
    ) {
        val project = dao.getProjectById(projectId) ?: return
        dao.updateProject(
            project.copy(
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun writeExportCacheFile(
        title: String,
        segments: List<SubtitleSegmentEntity>,
        format: ExportFormat,
        languageMode: ExportLanguageMode
    ): Uri = withContext(Dispatchers.IO) {
        val exportDir = File(context.cacheDir, "subtitles").apply { mkdirs() }
        val safeName = title.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(50).ifBlank { "subtitles" }
        val file = File(exportDir, "${safeName}.${format.extension}")
        val content = SubtitleFormatter.formatSubtitles(segments, format, languageMode)
        file.writeText(content, Charsets.UTF_8)
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    suspend fun writeSubtitlesToUri(
        destinationUri: Uri,
        segments: List<SubtitleSegmentEntity>,
        format: ExportFormat,
        languageMode: ExportLanguageMode
    ) = withContext(Dispatchers.IO) {
        val content = SubtitleFormatter.formatSubtitles(segments, format, languageMode)
        context.contentResolver.openOutputStream(destinationUri)?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        } ?: throw IllegalStateException("保存先ファイルを開けませんでした。")
    }

    suspend fun saveLiveSessionToProject(
        title: String,
        sourceLanguage: String,
        targetLanguage: String,
        entries: List<LiveTranscriptEntry>
    ): Long {
        val cleanedTitle = title.trim().ifBlank { "ライブ字幕_${System.currentTimeMillis() % 10000}" }
        val durationMs = entries.maxOfOrNull { it.endMs } ?: 0L
        val detectedLang = entries.firstOrNull { it.detectedLanguage.isNotBlank() }?.detectedLanguage.orEmpty()
        val hasTranslations = entries.any { it.translatedText.isNotBlank() }
        val projectId = dao.insertProject(
            VideoProjectEntity(
                title = cleanedTitle,
                videoUri = "",
                durationMs = durationMs,
                sourceLanguage = sourceLanguage,
                detectedLanguage = detectedLang,
                targetLanguage = targetLanguage,
                thumbnailPath = "",
                fileSizeBytes = 0L,
                status = if (hasTranslations) ProjectStatus.TRANSLATED else ProjectStatus.TRANSCRIBED
            )
        )
        val segments = entries.mapIndexed { idx, entry ->
            SubtitleSegmentEntity(
                projectId = projectId,
                segmentIndex = idx,
                startMs = entry.startMs,
                endMs = entry.endMs.coerceAtLeast(entry.startMs + 500L),
                originalText = entry.originalText,
                translatedText = entry.translatedText
            )
        }
        dao.insertSegments(segments)
        return projectId
    }

    companion object {
        private const val TAG = "TranscriptionRepo"
    }
}
