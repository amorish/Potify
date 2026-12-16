package app.myspoti.host.android

import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

/**
 * Android Auto playback speed presets for podcasts and audiobooks:
 * tapping the speed action cycles 1× → 1.5× → 2× → 2.5× → 3× → 1×.
 */
object PlaybackSpeedCycle {
    val PRESETS = floatArrayOf(1f, 1.5f, 2f, 2.5f, 3f)

    enum class Icon { X1, X1_5, X2, X2_5, X3 }

    /** Next preset strictly above [currentSpeed], wrapping back to 1× after 3×. */
    fun next(currentSpeed: Float): Float {
        if (currentSpeed.isNaN() || currentSpeed <= 0f) return PRESETS.first()
        return PRESETS.firstOrNull { it > currentSpeed + 0.02f } ?: PRESETS.first()
    }

    /** Icon representing [speed] on the car's transport bar (snaps to the nearest preset). */
    fun iconFor(speed: Float): Icon = when {
        speed.isNaN() || speed < 1.25f -> Icon.X1
        speed < 1.75f -> Icon.X1_5
        speed < 2.25f -> Icon.X2
        speed < 2.75f -> Icon.X2_5
        else -> Icon.X3
    }

    /** Short speed label without trailing zeroes, e.g. "1", "1.5", "2", "2.5", "3". */
    fun formatSpeed(speed: Float): String {
        val s = if (speed.isNaN() || speed <= 0f) 1f else speed
        val whole = round(s)
        return if (abs(s - whole) < 0.01f) whole.toInt().toString()
        else String.format(Locale.US, "%.2f", s).trimEnd('0').trimEnd('.')
    }
}
