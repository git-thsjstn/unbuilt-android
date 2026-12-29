package app.unbuilt.ui.haptics

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import app.unbuilt.data.settings.HapticLevel

/** What happened, rather than how to vibrate; [Haptics] picks the best effect per device. */
enum class Haptic { TAP, TICK, TOGGLE_ON, TOGGLE_OFF, CONFIRM, REJECT, DETENT, GESTURE_START, GESTURE_END, SUCCESS, LONG_PRESS, SHUTTER }

/**
 * Tactile feedback that respects the user's intensity setting. Uses rich composition
 * primitives (API 30+) where the motor supports them and falls back to view haptics.
 */
class Haptics(private val view: View, private val level: HapticLevel) {
    private val vibrator: Vibrator? by lazy {
        val ctx = view.context
        if (Build.VERSION.SDK_INT >= 31) {
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION") ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    operator fun invoke(h: Haptic) = perform(h)

    fun perform(h: Haptic) {
        if (level == HapticLevel.OFF) return
        if (composed(h)) return
        view.performHapticFeedback(constantFor(h))
    }

    private fun composed(h: Haptic): Boolean {
        if (Build.VERSION.SDK_INT < 31) return false // THUD and LOW_TICK primitives arrived in API 31
        val v = vibrator ?: return false
        if (!v.hasVibrator()) return false
        val s = level.scale
        val parts: List<Pair<Int, Float>> = when (h) {
            Haptic.TAP -> listOf(VibrationEffect.Composition.PRIMITIVE_CLICK to 0.6f)
            Haptic.TICK, Haptic.DETENT -> listOf(VibrationEffect.Composition.PRIMITIVE_TICK to if (h == Haptic.DETENT) 0.9f else 0.5f)
            Haptic.TOGGLE_ON -> listOf(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE to 0.5f, VibrationEffect.Composition.PRIMITIVE_CLICK to 0.7f)
            Haptic.TOGGLE_OFF -> listOf(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL to 0.5f)
            Haptic.CONFIRM, Haptic.SUCCESS -> listOf(VibrationEffect.Composition.PRIMITIVE_CLICK to 0.5f, VibrationEffect.Composition.PRIMITIVE_CLICK to 0.9f)
            Haptic.REJECT -> listOf(VibrationEffect.Composition.PRIMITIVE_THUD to 0.8f, VibrationEffect.Composition.PRIMITIVE_TICK to 0.6f)
            Haptic.GESTURE_START -> listOf(VibrationEffect.Composition.PRIMITIVE_LOW_TICK to 0.8f)
            Haptic.GESTURE_END -> listOf(VibrationEffect.Composition.PRIMITIVE_TICK to 0.7f)
            Haptic.LONG_PRESS -> listOf(VibrationEffect.Composition.PRIMITIVE_THUD to 0.6f)
            Haptic.SHUTTER -> listOf(VibrationEffect.Composition.PRIMITIVE_CLICK to 1f, VibrationEffect.Composition.PRIMITIVE_TICK to 0.6f)
        }
        val ids = parts.map { it.first }.distinct().toIntArray()
        // Every id above is a Composition.PRIMITIVE_* constant; lint can't follow them through the list.
        @SuppressLint("WrongConstant")
        val supported = v.areAllPrimitivesSupported(*ids)
        if (!supported) return false
        val comp = VibrationEffect.startComposition()
        parts.forEachIndexed { i, (id, scale) -> comp.addPrimitive(id, (scale * s).coerceIn(0f, 1f), if (i == 0) 0 else 40) }
        v.vibrate(comp.compose())
        return true
    }

    private fun constantFor(h: Haptic): Int = when (h) {
        Haptic.TAP -> HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.TICK, Haptic.DETENT -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
        Haptic.TOGGLE_ON -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.TOGGLE_OFF -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.VIRTUAL_KEY_RELEASE
        Haptic.CONFIRM, Haptic.SUCCESS -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.REJECT -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        Haptic.GESTURE_START -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.GESTURE_START else HapticFeedbackConstants.CLOCK_TICK
        Haptic.GESTURE_END -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.CLOCK_TICK
        Haptic.LONG_PRESS -> HapticFeedbackConstants.LONG_PRESS
        Haptic.SHUTTER -> HapticFeedbackConstants.KEYBOARD_TAP
    }
}

val LocalHaptics = staticCompositionLocalOf<Haptics?> { null }

@Composable
fun rememberHaptics(level: HapticLevel): Haptics {
    val view = LocalView.current
    return remember(view, level) { Haptics(view, level) }
}

/** Convenience accessor; a no-op outside the app theme (previews, tests). */
@Composable
fun haptics(): (Haptic) -> Unit {
    val h = LocalHaptics.current
    return remember(h) { { e: Haptic -> h?.perform(e) } }
}
