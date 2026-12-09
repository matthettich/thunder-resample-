package xyz.matthettich.resample.capture

import java.io.File

enum class CaptureStatus { IDLE, STARTING, RECORDING, ERROR }

data class CaptureState(
    val status: CaptureStatus = CaptureStatus.IDLE,
    /** 0..1 meter positions (-60..0 dBFS). */
    val meterL: Float = 0f,
    val meterR: Float = 0f,
    val clipped: Boolean = false,
    val elapsedMs: Long = 0,
    /** How long the input has been digital silence; the UI hints that an app may block capture. */
    val silentMs: Long = 0,
    val overruns: Int = 0,
    val usingFloat: Boolean = true,
    /** e.g. "float · 48000 Hz · mirror on", shown while recording so tests can be compared. */
    val formatInfo: String = "",
    /** Live diagnostics: AudioRecord reads so far and loudest sample (dBFS). */
    val debugInfo: String = "",
    val lastTake: File? = null,
    val message: String? = null,
)

/** Capture switches for finding what works on a given phone (both off = PLAN.md defaults). */
data class CaptureOptions(
    /** Skip float capture; some devices hand back silence for PCM_FLOAT playback capture. */
    val force16Bit: Boolean = false,
    /** Keep a tiny mirrored virtual display alive; some devices only feed capture audio with one. */
    val mirrorDisplay: Boolean = false,
)
