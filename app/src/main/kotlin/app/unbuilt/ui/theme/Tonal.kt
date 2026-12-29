package app.unbuilt.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import app.unbuilt.data.settings.ContrastLevel
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * Builds Material 3 colour schemes from a single seed colour using OKLCH tonal palettes.
 * Tones follow Material's 0–100 scale (perceived lightness), so any seed gives readable,
 * contrast-checked roles in light, dark and AMOLED modes.
 */
object Tonal {

    data class Lch(val l: Double, val c: Double, val h: Double)

    class Palette(private val hue: Double, private val chroma: Double) {
        fun tone(t: Int): Color = fromTone(t.toDouble(), chroma, hue)
    }

    fun seedLch(argb: Int): Lch {
        val (l, a, b) = srgbToOklab(argb)
        val h = (atan2(b, a) * 180 / PI).let { if (it < 0) it + 360 else it }
        return Lch(l, hypot(a, b), h)
    }

    fun scheme(seed: Int, dark: Boolean, contrast: ContrastLevel = ContrastLevel.STANDARD, amoled: Boolean = false, mono: Boolean = false): ColorScheme {
        val s = seedLch(seed)
        val c = if (mono) 0.0 else s.c.coerceIn(0.09, 0.2)
        val primary = Palette(s.h, c)
        val secondary = Palette(s.h, if (mono) 0.0 else (c * 0.35).coerceAtMost(0.05))
        val tertiary = Palette((s.h + 60) % 360, if (mono) 0.0 else c * 0.6)
        val neutral = Palette(s.h, if (mono) 0.0 else 0.006)
        val variant = Palette(s.h, if (mono) 0.0 else 0.018)
        val error = Palette(27.0, 0.19)

        // Contrast steps push key tones further from the surface.
        val k = when (contrast) { ContrastLevel.STANDARD -> 0; ContrastLevel.MEDIUM -> 1; ContrastLevel.HIGH -> 2 }
        fun lt(standard: Int, step: Int) = (standard + step * k).coerceIn(0, 100)

        return if (!dark) {
            lightColorScheme(
                primary = primary.tone(lt(40, -7)), onPrimary = primary.tone(100),
                primaryContainer = primary.tone(lt(90, -5)), onPrimaryContainer = primary.tone(lt(10, -5)),
                inversePrimary = primary.tone(80),
                secondary = secondary.tone(lt(40, -8)), onSecondary = secondary.tone(100),
                secondaryContainer = secondary.tone(lt(90, -4)), onSecondaryContainer = secondary.tone(lt(10, -5)),
                tertiary = tertiary.tone(lt(40, -7)), onTertiary = tertiary.tone(100),
                tertiaryContainer = tertiary.tone(lt(90, -5)), onTertiaryContainer = tertiary.tone(lt(10, -5)),
                background = neutral.tone(98), onBackground = neutral.tone(lt(10, -5)),
                surface = neutral.tone(98), onSurface = neutral.tone(lt(10, -5)),
                surfaceVariant = variant.tone(90), onSurfaceVariant = variant.tone(lt(30, -8)),
                surfaceTint = primary.tone(40),
                inverseSurface = neutral.tone(20), inverseOnSurface = neutral.tone(95),
                error = error.tone(lt(40, -6)), onError = error.tone(100),
                errorContainer = error.tone(90), onErrorContainer = error.tone(10),
                outline = variant.tone(lt(50, -10)), outlineVariant = variant.tone(lt(80, -8)),
                scrim = Color.Black,
                surfaceBright = neutral.tone(98), surfaceDim = neutral.tone(87),
                surfaceContainerLowest = neutral.tone(100), surfaceContainerLow = neutral.tone(96),
                surfaceContainer = neutral.tone(94), surfaceContainerHigh = neutral.tone(92),
                surfaceContainerHighest = neutral.tone(90),
            )
        } else {
            val base = if (amoled) 0 else 6
            darkColorScheme(
                primary = primary.tone(lt(80, 6)), onPrimary = primary.tone(lt(20, -6)),
                primaryContainer = primary.tone(lt(30, -4)), onPrimaryContainer = primary.tone(lt(90, 5)),
                inversePrimary = primary.tone(40),
                secondary = secondary.tone(lt(80, 6)), onSecondary = secondary.tone(lt(20, -6)),
                secondaryContainer = secondary.tone(lt(30, -4)), onSecondaryContainer = secondary.tone(lt(90, 5)),
                tertiary = tertiary.tone(lt(80, 6)), onTertiary = tertiary.tone(lt(20, -6)),
                tertiaryContainer = tertiary.tone(lt(30, -4)), onTertiaryContainer = tertiary.tone(lt(90, 5)),
                background = neutral.tone(base), onBackground = neutral.tone(lt(90, 5)),
                surface = neutral.tone(base), onSurface = neutral.tone(lt(90, 5)),
                surfaceVariant = variant.tone(30), onSurfaceVariant = variant.tone(lt(80, 8)),
                surfaceTint = primary.tone(80),
                inverseSurface = neutral.tone(90), inverseOnSurface = neutral.tone(20),
                error = error.tone(lt(80, 6)), onError = error.tone(20),
                errorContainer = error.tone(30), onErrorContainer = error.tone(90),
                outline = variant.tone(lt(60, 10)), outlineVariant = variant.tone(lt(30, 8)),
                scrim = Color.Black,
                surfaceBright = neutral.tone(if (amoled) 18 else 24), surfaceDim = neutral.tone(base),
                surfaceContainerLowest = neutral.tone(if (amoled) 0 else 4),
                surfaceContainerLow = neutral.tone(if (amoled) 4 else 10),
                surfaceContainer = neutral.tone(if (amoled) 6 else 12),
                surfaceContainerHigh = neutral.tone(if (amoled) 10 else 17),
                surfaceContainerHighest = neutral.tone(if (amoled) 14 else 22),
            )
        }
    }

    // ── colour maths ────────────────────────────────────────────────────────────────────────

    /** Colour at Material tone [tone] with the largest in-gamut chroma up to [chroma]. */
    fun fromTone(tone: Double, chroma: Double, hue: Double): Color {
        if (tone <= 0.0) return Color.Black
        if (tone >= 100.0) return Color.White
        val y = if (tone > 8) ((tone + 16) / 116).pow(3) else tone / 903.2963
        val l = cbrt(y) // OKLab L of the grey with that luminance
        val hr = hue * PI / 180
        var lo = 0.0; var hi = chroma
        if (inGamut(l, hi * cos(hr), hi * sin(hr))) lo = hi else repeat(18) {
            val mid = (lo + hi) / 2
            if (inGamut(l, mid * cos(hr), mid * sin(hr))) lo = mid else hi = mid
        }
        val (r, g, b) = oklabToLinear(l, lo * cos(hr), lo * sin(hr))
        return Color(encode(r), encode(g), encode(b))
    }

    private fun inGamut(l: Double, a: Double, b: Double): Boolean {
        val (r, g, bl) = oklabToLinear(l, a, b)
        val e = 1e-4
        return r in -e..1 + e && g in -e..1 + e && bl in -e..1 + e
    }

    private fun decode(c: Int): Double {
        val v = c / 255.0
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun encode(v: Double): Float {
        val x = v.coerceIn(0.0, 1.0)
        return (if (x <= 0.0031308) 12.92 * x else 1.055 * x.pow(1 / 2.4) - 0.055).toFloat()
    }

    fun srgbToOklab(argb: Int): Triple<Double, Double, Double> {
        val r = decode((argb shr 16) and 0xFF); val g = decode((argb shr 8) and 0xFF); val b = decode(argb and 0xFF)
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        return Triple(
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        )
    }

    private fun oklabToLinear(L: Double, a: Double, b: Double): Triple<Double, Double, Double> {
        val l = (L + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val m = (L - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val s = (L - 0.0894841775 * a - 1.2914855480 * b).pow(3)
        return Triple(
            4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
        )
    }

    /** WCAG contrast ratio between two colours. */
    fun contrast(a: Color, b: Color): Double {
        fun lum(c: Color): Double {
            fun ch(v: Float) = if (v <= 0.04045f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
            return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
        }
        val la = lum(a); val lb = lum(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }
}
