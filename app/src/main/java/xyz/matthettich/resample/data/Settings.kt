package xyz.matthettich.resample.data

import android.content.Context
import xyz.matthettich.resample.capture.CaptureOptions

/**
 * Everything the app remembers between runs. One store keeps capture, editor and export
 * settings in one place; fields are added as milestones land.
 */
data class Settings(
    // Capture (M1 self-test switches, moved to the Settings screen in M5).
    val force16Bit: Boolean = false,
    val mirrorDisplay: Boolean = false,
    // M2: retro GRAB and threshold trigger.
    val triggerMode: Boolean = false,
    val thresholdDb: Float = -50f,
    val holdMs: Int = 1500,
    val grabSeconds: Int = 60,
) {
    fun toCaptureOptions(): CaptureOptions = CaptureOptions(
        force16Bit = force16Bit,
        mirrorDisplay = mirrorDisplay,
        triggerMode = triggerMode,
        thresholdDb = thresholdDb,
        holdMs = holdMs,
        grabSeconds = grabSeconds.coerceIn(1, 120),
    )
}

/** SharedPreferences-backed [Settings]. Small, synchronous, no extra dependency. */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(): Settings = Settings(
        force16Bit = prefs.getBoolean("force16", false),
        mirrorDisplay = prefs.getBoolean("mirror", false),
        triggerMode = prefs.getBoolean("trigger", false),
        thresholdDb = prefs.getFloat("threshold_db", -50f),
        holdMs = prefs.getInt("hold_ms", 1500),
        grabSeconds = prefs.getInt("grab_seconds", 60),
    )

    fun save(s: Settings) {
        prefs.edit()
            .putBoolean("force16", s.force16Bit)
            .putBoolean("mirror", s.mirrorDisplay)
            .putBoolean("trigger", s.triggerMode)
            .putFloat("threshold_db", s.thresholdDb)
            .putInt("hold_ms", s.holdMs)
            .putInt("grab_seconds", s.grabSeconds)
            .apply()
    }
}
