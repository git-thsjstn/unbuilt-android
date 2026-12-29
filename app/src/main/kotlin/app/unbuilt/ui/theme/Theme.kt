package app.unbuilt.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import app.unbuilt.data.settings.Accent
import app.unbuilt.data.settings.AppSettings
import app.unbuilt.data.settings.ThemeMode
import app.unbuilt.model.MeasureSource

/** Colours outside the Material roles: measurement-source badges and diagram accents. */
@Immutable
data class ExtendedColors(
    val arMeasured: Color,
    val user: Color,
    val aiEstimate: Color,
    val success: Color,
    val warning: Color,
    val scanGlow: Color,
    val isDark: Boolean,
) {
    fun forSource(s: MeasureSource) = when (s) {
        MeasureSource.AR_MEASURED -> arMeasured
        MeasureSource.USER -> user
        MeasureSource.AI_ESTIMATE -> aiEstimate
    }
}

val LocalExtendedColors = staticCompositionLocalOf {
    ExtendedColors(Color(0xFF14A06F), Color(0xFF2F6BFF), Color(0xFFD98A00), Color(0xFF14A06F), Color(0xFFD98A00), Color(0xFF2F6BFF), false)
}
val LocalReduceMotion = staticCompositionLocalOf { false }

val Shapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

object Motion {
    /** Springy by default, instant when the user asked for reduced motion. */
    @Composable
    fun <T> spec(stiffness: Float = Spring.StiffnessMediumLow, damping: Float = Spring.DampingRatioLowBouncy): AnimationSpec<T> =
        if (LocalReduceMotion.current) snap() else spring(damping, stiffness)
}

fun isDark(settings: AppSettings, systemDark: Boolean) = when (settings.themeMode) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.AMOLED -> true
}

@Composable
fun UnbuiltTheme(settings: AppSettings = AppSettings(), content: @Composable () -> Unit) {
    val dark = isDark(settings, isSystemInDarkTheme())
    val context = LocalContext.current
    val amoled = settings.themeMode == ThemeMode.AMOLED
    val scheme = remember(settings.seed, settings.accent, dark, settings.contrast, amoled, settings.dynamicColor) {
        if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val s = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (amoled) s.copy(background = Color.Black, surface = Color.Black, surfaceDim = Color.Black, surfaceContainerLowest = Color.Black) else s
        } else {
            Tonal.scheme(settings.seed, dark, settings.contrast, amoled, mono = settings.accent == Accent.MONO)
        }
    }
    val ext = remember(scheme, dark) {
        ExtendedColors(
            arMeasured = if (dark) Color(0xFF4ADE9B) else Color(0xFF0E8A5F),
            user = if (dark) Color(0xFF8AB4FF) else Color(0xFF2456D6),
            aiEstimate = if (dark) Color(0xFFFFC266) else Color(0xFFB36B00),
            success = if (dark) Color(0xFF4ADE9B) else Color(0xFF0E8A5F),
            warning = if (dark) Color(0xFFFFC266) else Color(0xFFB36B00),
            scanGlow = scheme.primary,
            isDark = dark,
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    CompositionLocalProvider(
        LocalExtendedColors provides ext,
        LocalReduceMotion provides settings.reduceMotion,
    ) {
        MaterialTheme(colorScheme = scheme, typography = UnbuiltTypography, shapes = Shapes, content = content)
    }
}
