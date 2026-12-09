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
    val lastTake: File? = null,
    val message: String? = null,
)
