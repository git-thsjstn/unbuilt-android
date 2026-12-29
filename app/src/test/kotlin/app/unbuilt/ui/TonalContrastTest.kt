package app.unbuilt.ui

import app.unbuilt.data.settings.Accent
import app.unbuilt.data.settings.ContrastLevel
import app.unbuilt.ui.theme.Tonal
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every generated scheme keeps text readable (WCAG AA 4.5:1 for body text). */
class TonalContrastTest {
    @Test fun `text on its container meets AA for every accent, mode and contrast level`() {
        val seeds = Accent.entries.map { it.seed } + listOf(0xFFFFD400.toInt(), 0xFF00E5FF.toInt(), 0xFF8B0000.toInt())
        for (seed in seeds) for (dark in listOf(false, true)) for (level in ContrastLevel.entries) for (amoled in listOf(false, dark)) {
            val s = Tonal.scheme(seed, dark, level, amoled = amoled)
            val pairs = mapOf(
                "onPrimary/primary" to (s.onPrimary to s.primary),
                "onPrimaryContainer" to (s.onPrimaryContainer to s.primaryContainer),
                "onSecondaryContainer" to (s.onSecondaryContainer to s.secondaryContainer),
                "onSurface/surface" to (s.onSurface to s.surface),
                "onSurfaceVariant/surface" to (s.onSurfaceVariant to s.surface),
                "onErrorContainer" to (s.onErrorContainer to s.errorContainer),
            )
            for ((name, p) in pairs) {
                val c = Tonal.contrast(p.first, p.second)
                assertTrue("$name ${"%.2f".format(c)} for seed ${Integer.toHexString(seed)} dark=$dark $level amoled=$amoled", c >= 4.5)
            }
        }
    }
}
