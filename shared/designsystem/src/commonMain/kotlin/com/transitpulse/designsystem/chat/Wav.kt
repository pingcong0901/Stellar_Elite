package com.transitpulse.designsystem.chat

import kotlin.math.abs
import kotlin.math.sqrt

/** 16 位单声道 PCM ↔ WAV，以及音量计算（录音机共用）。 */
internal object Wav {
    const val SAMPLE_RATE = 16_000

    fun encode(pcm: ByteArray, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val out = ByteArray(44 + pcm.size)
        fun str(at: Int, s: String) = s.forEachIndexed { i, c -> out[at + i] = c.code.toByte() }
        fun int(at: Int, v: Int) { for (i in 0..3) out[at + i] = (v shr (8 * i)).toByte() }
        fun short(at: Int, v: Int) { out[at] = v.toByte(); out[at + 1] = (v shr 8).toByte() }
        str(0, "RIFF"); int(4, 36 + pcm.size); str(8, "WAVE")
        str(12, "fmt "); int(16, 16); short(20, 1); short(22, 1); int(24, sampleRate); int(28, sampleRate * 2); short(32, 2); short(34, 16)
        str(36, "data"); int(40, pcm.size)
        pcm.copyInto(out, 44)
        return out
    }

    /** 一段 16 位小端 PCM 的音量（0–1，按人声大致拉伸）。 */
    fun level(buf: ByteArray, len: Int): Float {
        if (len < 2) return 0f
        var sum = 0.0
        var n = 0
        var i = 0
        while (i + 1 < len) {
            val s = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)).toShort().toInt()
            sum += s.toDouble() * s
            n++
            i += 2
        }
        val rms = sqrt(sum / n) / 32768.0
        return (rms * 6).coerceIn(0.0, 1.0).toFloat()
    }

    fun durationMs(pcmBytes: Int, sampleRate: Int = SAMPLE_RATE) = pcmBytes / 2 * 1000L / sampleRate

    @Suppress("unused")
    private fun absMax(a: Int, b: Int) = maxOf(abs(a), abs(b))
}
