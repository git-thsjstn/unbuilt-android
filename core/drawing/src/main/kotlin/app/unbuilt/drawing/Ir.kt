package app.unbuilt.drawing

/**
 * Drawing intermediate representation. Coordinates are millimetres on the sheet,
 * origin top-left, y pointing down (the SVG convention). Renderers (Compose/Android
 * canvas, PDF, PNG, SVG, DXF) all consume this, so every export matches the screen.
 */
data class Pt(val x: Double, val y: Double) {
    operator fun plus(o: Pt) = Pt(x + o.x, y + o.y)
    operator fun minus(o: Pt) = Pt(x - o.x, y - o.y)
    operator fun times(s: Double) = Pt(x * s, y * s)
    fun dist(o: Pt) = kotlin.math.hypot(x - o.x, y - o.y)
}

/** Semantic line/text roles. Styles map each role to colour, weight and dash pattern (ISO 128 inspired). */
enum class Role {
    BORDER, FRAME, TITLE, TEXT, SMALL_TEXT,
    OUTLINE_THICK, OUTLINE_THIN, HIDDEN, CENTER, HATCH,
    DIMENSION, DIM_TEXT, LEADER, BALLOON, BALLOON_TEXT,
    TABLE_LINE, TABLE_HEADER, TABLE_TEXT,
    FLOW, FLOW_TEXT, SHADE, NODE, NODE_TEXT, ACCENT, IMAGE,
}

enum class Align { START, MIDDLE, END }

enum class FillKind { PAPER, PART, ACCENT, INK, ACCENT_SOFT }

/** [shade] is a lighting multiplier for PART fills (1 = flat). [alpha] 0..1. */
data class Fill(val kind: FillKind, val color: String? = null, val shade: Double = 1.0, val alpha: Double = 1.0)

sealed interface Item {
    val role: Role
    val partId: String?
}

data class LineItem(
    val a: Pt, val b: Pt,
    override val role: Role,
    override val partId: String? = null,
    /** #RRGGBB override for colour-coded items (flows). */
    val color: String? = null,
) : Item

data class PolyItem(
    val points: List<Pt>,
    val closed: Boolean,
    override val role: Role,
    val fill: Fill? = null,
    /** Holes (for even-odd filled rings such as cut shells). */
    val holes: List<List<Pt>> = emptyList(),
    override val partId: String? = null,
    val color: String? = null,
    /** Draw stroke; set false for fill-only items. */
    val stroke: Boolean = true,
) : Item

data class CircleItem(
    val c: Pt, val r: Double,
    override val role: Role,
    val fill: Fill? = null,
    override val partId: String? = null,
    val color: String? = null,
) : Item

data class TextItem(
    val p: Pt,
    val text: String,
    /** Cap height in mm (ISO 3098 sizes: 1.8, 2.5, 3.5, 5, 7). */
    val size: Double,
    override val role: Role,
    val align: Align = Align.START,
    val bold: Boolean = false,
    val rotationDeg: Double = 0.0,
    override val partId: String? = null,
    val color: String? = null,
) : Item

data class ImageItem(
    val x: Double, val y: Double, val w: Double, val h: Double,
    /** Logical reference resolved by the renderer (e.g. "photo"). */
    val ref: String,
    override val role: Role = Role.IMAGE,
    override val partId: String? = null,
) : Item

enum class SheetKind { SECTION, EXPLODED, SYSTEMS, OVERLAY, PARTS_LIST, MODEL }

data class Sheet(
    val title: String,
    val kind: SheetKind,
    val widthMm: Double,
    val heightMm: Double,
    val items: List<Item>,
    /** Scale label, e.g. "1:2", or "NTS" (not to scale). */
    val scaleLabel: String = "NTS",
    /** Paper-mm per real-mm for the main view; 0 if not to scale. */
    val scale: Double = 0.0,
)

enum class Paper(val label: String, val widthMm: Double, val heightMm: Double) {
    A4("A4", 297.0, 210.0),
    A3("A3", 420.0, 297.0),
    LETTER("Letter", 279.4, 215.9),
    TABLOID("Tabloid", 431.8, 279.4),
}

enum class Projection(val label: String) { THIRD_ANGLE("Third angle"), FIRST_ANGLE("First angle") }

/** Approximate text advance for the monospace technical font all renderers use. */
object TextMetrics {
    const val ADVANCE = 0.62
    fun width(text: String, size: Double) = text.length * size * ADVANCE
    fun fit(text: String, size: Double, maxWidth: Double): String {
        if (width(text, size) <= maxWidth) return text
        val max = (maxWidth / (size * ADVANCE)).toInt().coerceAtLeast(2)
        return text.take(max - 1) + "…"
    }
}
