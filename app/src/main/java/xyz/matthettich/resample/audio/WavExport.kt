package xyz.matthettich.resample.audio

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Turns an in-memory take into an export WAV (PLAN.md §2, Export): bit depth, mono sum
 * and the file-name pattern. Pure java.io, so the round trip is unit-tested on the JVM.
 */
object WavExport {

    /**
     * SHARE format. The take itself is 32-bit float, which some samplers reject, so a
     * shared copy is always 24-bit PCM: 8-bit-safe, wider support, and half the size.
     */
    val SHARE_FORMAT = SampleFormat.PCM24

    /** Samples and channel count as they should be written; mono sums the channels. */
    fun prepare(data: FloatArray, channels: Int, mono: Boolean): Pair<FloatArray, Int> =
        if (mono) Dsp.toMono(data, channels) to 1 else data to channels

    fun write(
        file: File,
        data: FloatArray,
        channels: Int,
        sampleRate: Int,
        format: SampleFormat,
        mono: Boolean,
    ): WavInfo {
        val (out, ch) = prepare(data, channels, mono)
        WavWriter(file, sampleRate, ch, format).use { w -> w.write(out, 0, out.size) }
        return WavInfo(sampleRate, ch, format, (out.size / ch).toLong())
    }

    /**
     * Writes the copy that SHARE hands to other apps. Channels and sample rate stay as
     * recorded; only the bit depth changes, so a stereo take does not become mono.
     */
    fun share(dest: File, data: FloatArray, channels: Int, sampleRate: Int): WavInfo =
        write(dest, data, channels, sampleRate, SHARE_FORMAT, mono = false)

    /**
     * Expands a naming pattern. Tokens: `{name}`, `{note}`, `{n}`, `{date}`.
     * Empty tokens collapse their separators, and the result is safe for both SAF and
     * FAT file names.
     */
    fun name(pattern: String, name: String, note: String?, index: Int, date: String): String {
        val filled = pattern
            .replace("{name}", name)
            .replace("{note}", note.orEmpty())
            .replace("{n}", "%02d".format(index))
            .replace("{date}", date)
        val tidy = filled.replace(Regex("_+"), "_").trim('_', ' ', '-', '.')
        val safe = tidy.replace(Regex("[\\\\/:*?\"<>|]"), "-").trim()
        return if (safe.isEmpty()) "sample" else safe
    }

    fun dateStamp(date: Date = Date()): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(date)

    /**
     * Adds `_2`, `_3` … before the extension until the name is free in the folder.
     * Document providers otherwise rename duplicates to "name.wav (1)", which hides the
     * extension and makes some sample browsers skip the file.
     */
    fun uniqueName(base: String, taken: Set<String>): String {
        if (base !in taken) return base
        return withCopySuffix(base, 2, taken)
    }

    /**
     * Names for a set (a chopped take) so the numbering stays consistent: either every file
     * gets its plain name, or every file gets the same `_2` copy marker. Otherwise a single
     * export of the same take pushes only chop 1 to `_01_2`, which looks like a different set.
     */
    fun uniqueSet(bases: List<String>, taken: Set<String>): List<String> {
        if (bases.none { it in taken }) return bases
        var n = 2
        while (true) {
            // One marker for the whole set, so all the file names agree.
            val candidates = bases.map { withMarker(it, n) }
            if (candidates.none { it in taken }) return candidates
            n++
        }
    }

    private fun withMarker(base: String, n: Int): String {
        val dot = base.lastIndexOf('.')
        val stem = if (dot > 0) base.substring(0, dot) else base
        val ext = if (dot > 0) base.substring(dot) else ""
        return "${stem}_$n$ext"
    }

    private fun withCopySuffix(base: String, from: Int, taken: Set<String>): String {
        val dot = base.lastIndexOf('.')
        val stem = if (dot > 0) base.substring(0, dot) else base
        val ext = if (dot > 0) base.substring(dot) else ""
        var n = from
        while ("${stem}_$n$ext" in taken) n++
        return "${stem}_$n$ext"
    }
}
