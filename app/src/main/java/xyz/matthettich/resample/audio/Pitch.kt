package xyz.matthettich.resample.audio

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt

/**
 * YIN pitch estimate for naming samples (PLAN.md §2: "bass_C2_01.wav"). Good enough for
 * a steady one-shot note; returns null when the take is silent or unpitched.
 */
object Pitch {
    private val NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    fun detect(
        data: FloatArray,
        channels: Int,
        sampleRate: Int,
        minHz: Float = 30f,
        maxHz: Float = 1200f,
    ): Float? = detectMono(Dsp.toMono(data, channels), sampleRate, minHz, maxHz)

    fun detectMono(x: FloatArray, sampleRate: Int, minHz: Float = 30f, maxHz: Float = 1200f): Float? {
        val minTau = maxOf(2, (sampleRate / maxHz).toInt())
        val maxTau = minOf(x.size / 2, (sampleRate / minHz).toInt())
        if (maxTau <= minTau + 1) return null
        val window = maxTau // one full period of the lowest note
        val span = window + maxTau
        if (x.size < span) return null

        // Analyse the loudest window, so leading silence does not break the estimate.
        var bestStart = 0
        var bestEnergy = -1.0
        var s = 0
        while (s + span <= x.size) {
            var e = 0.0
            for (i in 0 until window) {
                val v = x[s + i]
                e += v * v
            }
            if (e > bestEnergy) {
                bestEnergy = e
                bestStart = s
            }
            s += window
        }
        if (bestEnergy / window <= 1e-8) return null // ~-80 dBFS: effectively silent

        val diff = DoubleArray(maxTau + 1)
        for (tau in 1..maxTau) {
            var sum = 0.0
            for (i in 0 until window) {
                val d = x[bestStart + i] - x[bestStart + i + tau]
                sum += d * d
            }
            diff[tau] = sum
        }
        val cmnd = DoubleArray(maxTau + 1)
        cmnd[0] = 1.0
        var running = 0.0
        for (tau in 1..maxTau) {
            running += diff[tau]
            cmnd[tau] = if (running <= 0.0) 1.0 else diff[tau] * tau / running
        }
        var tau = -1
        var t = minTau
        while (t <= maxTau) {
            if (cmnd[t] < 0.15) {
                // Walk to the bottom of this dip: YIN's first minimum, not a later octave.
                while (t + 1 <= maxTau && cmnd[t + 1] < cmnd[t]) t++
                tau = t
                break
            }
            t++
        }
        if (tau < 0) {
            var best = minTau
            for (i in minTau..maxTau) if (cmnd[i] < cmnd[best]) best = i
            if (cmnd[best] > 0.35) return null
            tau = best
        }
        val refined = if (tau in 1 until maxTau) {
            val s0 = cmnd[tau - 1]
            val s1 = cmnd[tau]
            val s2 = cmnd[tau + 1]
            val denom = 2 * (2 * s1 - s2 - s0)
            if (abs(denom) < 1e-12) tau.toDouble() else tau + (s2 - s0) / denom
        } else {
            tau.toDouble()
        }
        if (refined <= 0.0) return null
        val hz = (sampleRate / refined).toFloat()
        return if (hz in minHz..maxHz) hz else null
    }

    /** Nearest equal-tempered note name, e.g. "A4" or "C#2"; null if out of MIDI range. */
    fun noteName(hz: Float): String? {
        if (hz <= 0f) return null
        val midi = (69 + 12 * log2(hz / 440.0)).roundToInt()
        if (midi < 0 || midi > 127) return null
        return NAMES[midi % 12] + (midi / 12 - 1)
    }

    /** Note name safe for a file name ("C#2" → "Cs2"). */
    fun fileNameNote(hz: Float): String? = noteName(hz)?.replace("#", "s")
}
