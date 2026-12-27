package com.example.data.model

import com.example.data.local.SubtitleSegmentEntity
import java.util.Locale

enum class SubtitleDisplayMode {
    ORIGINAL,
    TRANSLATED,
    BILINGUAL
}

enum class ExportFormat(val extension: String, val mimeType: String, val label: String) {
    SRT("srt", "application/x-subrip", "SRT (.srt)"),
    VTT("vtt", "text/vtt", "WebVTT (.vtt)")
}

enum class ExportLanguageMode(val label: String) {
    ORIGINAL("原文のみ"),
    TRANSLATED("翻訳のみ"),
    BILINGUAL("原文 + 翻訳")
}

object ProjectStatus {
    const val READY = "READY"
    const val TRANSCRIBED = "TRANSCRIBED"
    const val TRANSLATED = "TRANSLATED"
}

object SubtitleFormatter {

    fun formatCompactTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSeconds = safe / 1000L
        val minutes = (totalSeconds / 60L) % 60L
        val hours = totalSeconds / 3600L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatPreciseTime(ms: Long, separator: Char = '.'): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe / 60_000L) % 60L
        val seconds = (safe / 1_000L) % 60L
        val millis = safe % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d%c%03d", hours, minutes, seconds, separator, millis)
    }

    fun formatDurationBadge(ms: Long): String = formatCompactTime(ms)

    fun formatSubtitles(
        segments: List<SubtitleSegmentEntity>,
        format: ExportFormat,
        languageMode: ExportLanguageMode
    ): String {
        val sorted = segments.sortedBy { it.startMs }
        val sb = StringBuilder()
        if (format == ExportFormat.VTT) {
            sb.appendLine("WEBVTT")
            sb.appendLine()
        }
        val sep = if (format == ExportFormat.SRT) ',' else '.'
        sorted.forEachIndexed { idx, seg ->
            val body = when (languageMode) {
                ExportLanguageMode.ORIGINAL -> seg.originalText.trim()
                ExportLanguageMode.TRANSLATED -> seg.translatedText.ifBlank { seg.originalText }.trim()
                ExportLanguageMode.BILINGUAL -> {
                    val orig = seg.originalText.trim()
                    val trans = seg.translatedText.trim()
                    if (trans.isNotEmpty() && trans != orig) "$orig\n$trans" else orig
                }
            }
            if (body.isNotEmpty()) {
                sb.appendLine(idx + 1)
                sb.appendLine("${formatPreciseTime(seg.startMs, sep)} --> ${formatPreciseTime(seg.endMs, sep)}")
                sb.appendLine(body)
                sb.appendLine()
            }
        }
        return sb.toString().trimEnd() + "\n"
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun parseTimeInputToMs(input: String): Long? {
        val trimmed = input.trim().replace(',', '.')
        val parts = trimmed.split(":")
        return try {
            when (parts.size) {
                3 -> {
                    val h = parts[0].toLong()
                    val m = parts[1].toLong()
                    val secParts = parts[2].split(".")
                    val s = secParts[0].toLong()
                    val ms = secParts.getOrNull(1)?.padEnd(3, '0')?.take(3)?.toLong() ?: 0L
                    (h * 3600L + m * 60L + s) * 1000L + ms
                }
                2 -> {
                    val m = parts[0].toLong()
                    val secParts = parts[1].split(".")
                    val s = secParts[0].toLong()
                    val ms = secParts.getOrNull(1)?.padEnd(3, '0')?.take(3)?.toLong() ?: 0L
                    (m * 60L + s) * 1000L + ms
                }
                1 -> {
                    val secParts = parts[0].split(".")
                    val s = secParts[0].toLong()
                    val ms = secParts.getOrNull(1)?.padEnd(3, '0')?.take(3)?.toLong() ?: 0L
                    s * 1000L + ms
                }
                else -> null
            }
        } catch (_: NumberFormatException) {
            null
        }
    }
}
