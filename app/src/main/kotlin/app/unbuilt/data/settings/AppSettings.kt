package app.unbuilt.data.settings

import app.unbuilt.drawing.Paper
import app.unbuilt.drawing.Projection
import app.unbuilt.model.LengthUnit

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark"), AMOLED("AMOLED black") }

/** Accent seeds. [CUSTOM] uses [AppSettings.customSeed]. */
enum class Accent(val label: String, val seed: Int) {
    COBALT("Cobalt", 0xFF2F6BFF.toInt()),
    EMBER("Ember", 0xFFFF5A1F.toInt()),
    VIRIDIAN("Viridian", 0xFF0FA37F.toInt()),
    ULTRAVIOLET("Ultraviolet", 0xFF7C4DFF.toInt()),
    MONO("Mono", 0xFF6B7280.toInt()),
    CUSTOM("Custom", 0xFF2F6BFF.toInt()),
}

enum class ContrastLevel(val label: String) { STANDARD("Standard"), MEDIUM("Medium"), HIGH("High") }

enum class HapticLevel(val label: String, val scale: Float) {
    OFF("Off", 0f), SUBTLE("Subtle", 0.45f), STANDARD("Standard", 0.75f), STRONG("Strong", 1f),
}

/** Models offered in Settings. The id is sent to the API as-is. */
enum class ClaudeModel(val id: String, val label: String, val blurb: String) {
    OPUS("claude-opus-5-5", "Opus 5.5", "Most detailed teardowns"),
    SONNET("claude-sonnet-5-5", "Sonnet 5.5", "Faster, still detailed"),
    HAIKU("claude-haiku-5-5", "Haiku 5.5", "Quickest and cheapest"),
    ;
    companion object { fun byId(id: String) = entries.firstOrNull { it.id == id } ?: OPUS }
}

enum class AnalysisDepth(val label: String, val effort: String) {
    QUICK("Quick", "medium"), DETAILED("Detailed", "high"), EXHAUSTIVE("Exhaustive", "max"),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.COBALT,
    val customSeed: Int = Accent.COBALT.seed,
    val dynamicColor: Boolean = false,
    val contrast: ContrastLevel = ContrastLevel.STANDARD,
    val reduceMotion: Boolean = false,
    val haptics: HapticLevel = HapticLevel.STANDARD,
    val unit: LengthUnit = LengthUnit.MM,
    val projection: Projection = Projection.THIRD_ANGLE,
    val paper: Paper = Paper.A3,
    val drawingStyleId: String = "technical",
    val claudeModel: String = ClaudeModel.OPUS.id,
    val depth: AnalysisDepth = AnalysisDepth.DETAILED,
    val geminiModel: String = DEFAULT_GEMINI_IMAGE_MODEL,
    /** Optional overrides of the build-time Supabase settings. Empty = use BuildConfig. */
    val supabaseUrl: String = "",
    val supabaseAnonKey: String = "",
    val googleWebClientId: String = "",
    val autoSync: Boolean = true,
    val syncOnWifiOnly: Boolean = false,
    val author: String = "",
    val samplesSeeded: Boolean = false,
) {
    val seed: Int get() = if (accent == Accent.CUSTOM) customSeed else accent.seed

    companion object {
        /** Gemini image model used for AI art remixes; editable in Settings. */
        const val DEFAULT_GEMINI_IMAGE_MODEL = "gemini-nano-banana-3"
    }
}

private fun <E : Enum<E>> enumOr(values: Array<E>, name: String?, fallback: E): E = values.firstOrNull { it.name == name } ?: fallback

internal object SettingsCodec {
    fun themeMode(s: String?) = enumOr(ThemeMode.entries.toTypedArray(), s, ThemeMode.SYSTEM)
    fun accent(s: String?) = enumOr(Accent.entries.toTypedArray(), s, Accent.COBALT)
    fun contrast(s: String?) = enumOr(ContrastLevel.entries.toTypedArray(), s, ContrastLevel.STANDARD)
    fun haptics(s: String?) = enumOr(HapticLevel.entries.toTypedArray(), s, HapticLevel.STANDARD)
    fun unit(s: String?) = enumOr(LengthUnit.entries.toTypedArray(), s, LengthUnit.MM)
    fun projection(s: String?) = enumOr(Projection.entries.toTypedArray(), s, Projection.THIRD_ANGLE)
    fun paper(s: String?) = enumOr(Paper.entries.toTypedArray(), s, Paper.A3)
    fun depth(s: String?) = enumOr(AnalysisDepth.entries.toTypedArray(), s, AnalysisDepth.DETAILED)
}
