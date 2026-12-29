package app.unbuilt.drawing

enum class PartFillMode { NONE, TINT, FULL }

/**
 * Visual style for a drawing. Colours are #RRGGBB. Weights are stroke widths in mm.
 * Changing the style never changes geometry, so every style exports the same CAD data.
 */
data class DrawingStyle(
    val id: String,
    val name: String,
    val paper: String,
    val ink: String,
    val faint: String,
    val accent: String,
    val dimension: String,
    val hatch: String,
    val thick: Double = 0.5,
    val thin: Double = 0.25,
    val partFill: PartFillMode = PartFillMode.TINT,
    val fontFamily: String = "monospace",
    /** Hand-drawn wobble in mm (0 = crisp). */
    val jitter: Double = 0.0,
    /** Neon glow under strokes. */
    val glow: Boolean = false,
    val description: String = "",
) {
    fun color(role: Role): String = when (role) {
        Role.BORDER, Role.FRAME, Role.TITLE, Role.TEXT, Role.OUTLINE_THICK, Role.OUTLINE_THIN,
        Role.TABLE_LINE, Role.TABLE_TEXT, Role.TABLE_HEADER, Role.NODE, Role.NODE_TEXT, Role.BALLOON_TEXT -> ink
        Role.SMALL_TEXT, Role.HIDDEN -> faint
        Role.CENTER -> accent
        Role.HATCH -> hatch
        Role.DIMENSION, Role.DIM_TEXT -> dimension
        Role.LEADER, Role.BALLOON -> ink
        Role.FLOW, Role.FLOW_TEXT, Role.ACCENT -> accent
        Role.SHADE, Role.IMAGE -> ink
    }

    fun weight(role: Role): Double = when (role) {
        Role.BORDER -> thick * 1.4
        Role.OUTLINE_THICK -> thick
        Role.FRAME, Role.TABLE_LINE, Role.NODE -> thin * 1.2
        Role.FLOW -> thick * 0.9
        Role.HATCH -> thin * 0.7
        Role.SHADE -> 0.08
        else -> thin
    }

    /** Dash pattern in mm, or null for continuous. Scaled by [weight] in renderers that need it. */
    fun dash(role: Role): DoubleArray? = when (role) {
        Role.HIDDEN -> doubleArrayOf(3.0, 1.5)
        Role.CENTER -> doubleArrayOf(8.0, 1.5, 1.0, 1.5)
        else -> null
    }

    companion object {
        val TECHNICAL = DrawingStyle(
            "technical", "Technical", paper = "#FFFFFF", ink = "#1B1F24", faint = "#6B7280", accent = "#2563EB",
            dimension = "#1B1F24", hatch = "#374151", partFill = PartFillMode.TINT,
            description = "Clean ISO-style engineering sheet.",
        )
        val BLUEPRINT = DrawingStyle(
            "blueprint", "Blueprint", paper = "#0B3A75", ink = "#EAF2FF", faint = "#9DB8E0", accent = "#FFD166",
            dimension = "#CFE0FF", hatch = "#BFD3F5", partFill = PartFillMode.NONE,
            description = "White lines on cyanotype blue.",
        )
        val PATENT = DrawingStyle(
            "patent", "Patent 1890", paper = "#F7F1E3", ink = "#1A1A1A", faint = "#5A5A5A", accent = "#1A1A1A",
            dimension = "#1A1A1A", hatch = "#1A1A1A", thick = 0.45, thin = 0.18, partFill = PartFillMode.NONE,
            fontFamily = "serif", description = "Victorian patent office ink drawing.",
        )
        val DA_VINCI = DrawingStyle(
            "davinci", "Codex sketch", paper = "#EFDDB8", ink = "#5B3A1E", faint = "#8A6A45", accent = "#8B2E16",
            dimension = "#6E4A2A", hatch = "#7A5532", thick = 0.45, thin = 0.22, partFill = PartFillMode.TINT,
            fontFamily = "serif", jitter = 0.35, description = "Sepia notebook study with a hand-drawn wobble.",
        )
        val NEON = DrawingStyle(
            "neon", "Neon", paper = "#07070F", ink = "#5CF2FF", faint = "#3A7C8A", accent = "#FF4FD8",
            dimension = "#B7FF5C", hatch = "#2E8FA3", thick = 0.45, thin = 0.22, partFill = PartFillMode.TINT,
            glow = true, description = "Glowing cyber-schematic on black.",
        )
        val TOY = DrawingStyle(
            "toy", "Toy kit", paper = "#FFF9F0", ink = "#2B2B2B", faint = "#7A7A7A", accent = "#FF6B35",
            dimension = "#2B2B2B", hatch = "#2B2B2B", thick = 0.8, thin = 0.35, partFill = PartFillMode.FULL,
            description = "Chunky outlines and saturated colours, like a model-kit instruction sheet.",
        )
        val MONO = DrawingStyle(
            "mono", "Mono", paper = "#FFFFFF", ink = "#000000", faint = "#555555", accent = "#000000",
            dimension = "#000000", hatch = "#000000", partFill = PartFillMode.NONE,
            description = "Pure black line art for printing and laser cutting.",
        )

        val ALL = listOf(TECHNICAL, BLUEPRINT, PATENT, DA_VINCI, NEON, TOY, MONO)
        fun byId(id: String) = ALL.firstOrNull { it.id == id } ?: TECHNICAL
    }
}

/** Colour helpers shared by renderers. */
object Colors {
    fun parse(hex: String): Int {
        val h = hex.removePrefix("#")
        val v = h.toLongOrNull(16) ?: 0x888888
        return if (h.length <= 6) (0xFF000000 or v).toInt() else v.toInt()
    }

    fun rgb(c: Int) = Triple((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)

    fun toHex(c: Int): String { val (r, g, b) = rgb(c); return String.format("#%02X%02X%02X", r, g, b) }

    fun mix(a: String, b: String, t: Double): String {
        val (ar, ag, ab) = rgb(parse(a)); val (br, bg, bb) = rgb(parse(b))
        fun m(x: Int, y: Int) = (x + (y - x) * t.coerceIn(0.0, 1.0)).toInt().coerceIn(0, 255)
        return String.format("#%02X%02X%02X", m(ar, br), m(ag, bg), m(ab, bb))
    }

    fun shade(hex: String, k: Double): String {
        val (r, g, b) = rgb(parse(hex))
        fun s(x: Int) = (x * k).toInt().coerceIn(0, 255)
        return String.format("#%02X%02X%02X", s(r), s(g), s(b))
    }

    /** Resolves a fill to a concrete colour for [style]. */
    fun fill(fill: Fill, style: DrawingStyle): String = when (fill.kind) {
        FillKind.PAPER -> style.paper
        FillKind.INK -> style.ink
        FillKind.ACCENT -> style.accent
        FillKind.ACCENT_SOFT -> mix(style.paper, style.accent, 0.15)
        FillKind.PART -> {
            val base = fill.color ?: style.faint
            when (style.partFill) {
                PartFillMode.NONE -> shade(mix(style.paper, style.ink, 0.06 + (1 - fill.shade).coerceIn(0.0, 1.0) * 0.25), 1.0)
                PartFillMode.TINT -> shade(mix(style.paper, base, 0.45), fill.shade)
                PartFillMode.FULL -> shade(base, fill.shade)
            }
        }
    }
}
