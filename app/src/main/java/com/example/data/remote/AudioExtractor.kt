package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.min

data class VideoMetadata(
    val displayName: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val thumbnailPath: String
)

class AudioExtractor(private val context: Context) {

    suspend fun readVideoMetadata(uri: Uri): VideoMetadata = withContext(Dispatchers.IO) {
        var displayName = "動画_${System.currentTimeMillis() % 10000}"
        var fileSizeBytes = 0L

        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    val raw = cursor.getString(nameIdx)
                    if (!raw.isNullOrBlank()) {
                        displayName = raw.substringBeforeLast('.')
                    }
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    fileSizeBytes = cursor.getLong(sizeIdx)
                }
            }
        }

        var durationMs = 0L
        var thumbnailPath = ""
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L

            val frameTimeUs = min(durationMs * 1000L / 5L, 1_500_000L).coerceAtLeast(0L)
            val bitmap: Bitmap? = retriever.getFrameAtTime(
                frameTimeUs,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            ) ?: retriever.frameAtTime

            if (bitmap != null) {
                val thumbDir = File(context.cacheDir, "thumbnails").apply { mkdirs() }
                val thumbFile = File(thumbDir, "thumb_${System.currentTimeMillis()}.jpg")
                FileOutputStream(thumbFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                bitmap.recycle()
                thumbnailPath = thumbFile.absolutePath
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read metadata/thumbnail for $uri", e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        VideoMetadata(
            displayName = displayName,
            durationMs = durationMs,
            fileSizeBytes = fileSizeBytes,
            thumbnailPath = thumbnailPath
        )
    }

    /**
     * Extracts the audio track from the selected video URI into an M4A container
     * so only the compact audio track is uploaded to the Whisper API.
     */
    suspend fun extractAudioToM4a(uri: Uri): File = withContext(Dispatchers.IO) {
        val outputDir = File(context.cacheDir, "audio_extract").apply { mkdirs() }
        val outputFile = File(outputDir, "whisper_audio_${System.currentTimeMillis()}.m4a")

        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(context, uri, null)

            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }

            if (audioTrackIndex == -1 || audioFormat == null) {
                throw IllegalStateException("この動画には音声トラックが含まれていません。")
            }

            extractor.selectTrack(audioTrackIndex)
            val maxInputSize = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(64 * 1024)
            } else {
                256 * 1024
            }

            val mime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            // MediaMuxer MPEG_4 natively accepts AAC/MP4A audio; if another codec is present,
            // fall back to copying the original video file if it fits under 25MB.
            if (mime != MediaFormat.MIMETYPE_AUDIO_AAC) {
                Log.i(TAG, "Audio mime is $mime (non-AAC); falling back to raw media copy.")
                return@withContext copyRawFallback(uri, outputDir)
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxerTrackIndex = muxer.addTrack(audioFormat)
            muxer.start()

            val buffer = ByteBuffer.allocate(maxInputSize)
            val bufferInfo = MediaCodec.BufferInfo()

            while (true) {
                buffer.clear()
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                bufferInfo.flags = extractor.sampleFlags
                muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
                extractor.advance()
            }

            muxer.stop()
            muxer.release()
            muxer = null

            if (!outputFile.exists() || outputFile.length() == 0L) {
                return@withContext copyRawFallback(uri, outputDir)
            }

            outputFile
        } catch (e: IllegalStateException) {
            cleanupFile(outputFile)
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "MediaMuxer extraction failed, attempting raw media fallback", e)
            cleanupFile(outputFile)
            copyRawFallback(uri, outputDir)
        } finally {
            try {
                muxer?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun copyRawFallback(uri: Uri, outputDir: File): File {
        val fallbackFile = File(outputDir, "whisper_media_${System.currentTimeMillis()}.mp4")
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("選択した動画ファイルを開けませんでした。")
        inputStream.use { input ->
            FileOutputStream(fallbackFile).use { output ->
                val buf = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > GeminiTranscriptionService.MAX_INLINE_AUDIO_BYTES) {
                        cleanupFile(fallbackFile)
                        throw IllegalArgumentException(
                            "動画サイズが上限（18MB）を超えています。AAC音声のMP4動画または短い動画をお試しください。"
                        )
                    }
                    output.write(buf, 0, read)
                }
            }
        }
        return fallbackFile
    }

    private fun cleanupFile(file: File) {
        try {
            if (file.exists()) file.delete()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val TAG = "AudioExtractor"
    }
}
