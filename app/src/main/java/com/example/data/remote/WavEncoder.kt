package com.example.data.remote

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

object WavEncoder {
    const val SAMPLE_RATE = 16000
    const val CHANNELS = 1
    const val BITS_PER_SAMPLE = 16

    /**
     * Computes normalized RMS amplitude in 0f..1f for a PCM 16-bit little-endian byte buffer.
     */
    fun computeRmsNormalized(pcmBytes: ByteArray, length: Int): Float {
        val sampleCount = length / 2
        if (sampleCount <= 0) return 0f
        var sumSq = 0.0
        var i = 0
        while (i + 1 < length) {
            val lo = pcmBytes[i].toInt() and 0xFF
            val hi = pcmBytes[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val normalized = sample / 32768.0
            sumSq += normalized * normalized
            i += 2
        }
        val rms = sqrt(sumSq / sampleCount)
        return (rms * 3.5).coerceIn(0.0, 1.0).toFloat()
    }

    /**
     * Wraps raw 16kHz mono 16-bit PCM bytes in a valid RIFF/WAVE byte array.
     */
    fun encodePcmToWavBytes(pcmData: ByteArray): ByteArray {
        val byteRate = SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8)
        val blockAlign = (CHANNELS * (BITS_PER_SAMPLE / 8)).toShort()
        val dataSize = pcmData.size
        val chunkSize = 36 + dataSize

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(chunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort())
            putShort(CHANNELS.toShort())
            putInt(SAMPLE_RATE)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(BITS_PER_SAMPLE.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        val result = ByteArray(header.size + pcmData.size)
        System.arraycopy(header, 0, result, 0, header.size)
        System.arraycopy(pcmData, 0, result, header.size, pcmData.size)
        return result
    }

    fun writePcmToWavFile(pcmData: ByteArray, outputFile: File) {
        val wavBytes = encodePcmToWavBytes(pcmData)
        FileOutputStream(outputFile).use { out ->
            out.write(wavBytes)
        }
    }

    fun concatenateChunks(chunks: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        chunks.forEach { out.write(it) }
        return out.toByteArray()
    }
}
