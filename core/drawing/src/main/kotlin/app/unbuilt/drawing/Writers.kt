package app.unbuilt.drawing

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.sin

/** Deterministic hand-drawn wobble so sketch styles render identically on screen and in files. */
object Sketch {
    private fun noise(seed: Double): Double { val s = sin(seed * 12.9898 + 78.233) * 43758.5453; return (s - kotlin.math.floor(s)) * 2 - 1 }

    fun wobble(points: List<Pt>, closed: Boolean, amount: Double): List<Pt> {
        if (amount <= 0 || points.size < 2) return points
        val out = ArrayList<Pt>()
        val n = if (closed) points.size else points.size - 1
        for (i in 0 until n) {
            val a = points[i]; val b = points[(i + 1) % points.size]
            val len = hypot(b.x - a.x, b.y - a.y)
            val steps = ceil(len / 3.0).toInt().coerceIn(1, 60)
            val nx = if (len > 0) -(b.y - a.y) / len else 0.0; val ny = if (len > 0) (b.x - a.x) / len else 0.0
            for (k in 0 until steps) {
                val t = k.toDouble() / steps
                val p = Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                val off = noise(p.x * 0.37 + p.y * 1.13) * amount * (if (k == 0) 0.3 else 1.0)
                out += Pt(p.x + nx * off, p.y + ny * off)
            }
        }
        if (!closed) out += points.last()
        return out
    }
}

object SvgWriter {
    private fun f(v: Double) = String.format(Locale.US, "%.3f", v).trimEnd('0').trimEnd('.')

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** @param images logical image ref → href (data URI or relative file). */
    fun write(sheet: Sheet, style: DrawingStyle, images: Map<String, String> = emptyMap()): String = buildString {
        val w = sheet.widthMm; val h = sheet.heightMm
        append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        append("""<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" """)
        append("""width="${f(w)}mm" height="${f(h)}mm" viewBox="0 0 ${f(w)} ${f(h)}">""").append('\n')
        append("<title>${esc(sheet.title)}</title>\n")
        append("<defs><style>\n")
        for (role in Role.entries) {
            val dash = style.dash(role)?.joinToString(",") { f(it) }
            append(".r-${role.name}{stroke:${style.color(role)};stroke-width:${f(style.weight(role))};fill:none;stroke-linecap:round;stroke-linejoin:round")
            if (dash != null) append(";stroke-dasharray:$dash")
            append("}\n")
        }
        append("text{font-family:${style.fontFamily},monospace;stroke:none}\n")
        append("</style>")
        if (style.glow) {
            append("""<filter id="glow" x="-5%" y="-5%" width="110%" height="110%"><feGaussianBlur stdDeviation="0.6" result="b"/>""")
            append("""<feMerge><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge></filter>""")
        }
        append("</defs>\n")
        append("""<rect x="0" y="0" width="${f(w)}" height="${f(h)}" fill="${style.paper}"/>""").append('\n')
        append(if (style.glow) """<g filter="url(#glow)">""" else "<g>").append('\n')
        // Consecutive items of one part share a group, so each part is one selectable object in
        // Illustrator or Inkscape while the painter's order of the drawing is kept.
        var open: String? = null
        var run = 0
        for (item in sheet.items) {
            if (item.partId != open) {
                if (open != null) append("</g>\n")
                open = item.partId
                if (open != null) append("""<g id="part-${esc(open)}-${++run}" class="part" data-part="${esc(open)}">""").append('\n')
            }
            item(item, style, images)
        }
        if (open != null) append("</g>\n")
        append("</g>\n</svg>\n")
    }

    private fun StringBuilder.part(id: String?) { if (id != null) append(""" data-part="${esc(id)}"""") }

    private fun pathOf(points: List<Pt>, closed: Boolean, jitter: Double): String {
        val pts = Sketch.wobble(points, closed, jitter)
        if (pts.isEmpty()) return ""
        return buildString {
            append("M${f(pts[0].x)} ${f(pts[0].y)}")
            for (i in 1 until pts.size) append("L${f(pts[i].x)} ${f(pts[i].y)}")
            if (closed) append("Z")
        }
    }

    private fun StringBuilder.item(item: Item, style: DrawingStyle, images: Map<String, String>) {
        val jitter = if (item.role == Role.SHADE || item.role == Role.HATCH) style.jitter * 0.3 else style.jitter
        when (item) {
            is LineItem -> {
                append("""<path class="r-${item.role.name}" d="${pathOf(listOf(item.a, item.b), false, jitter)}"""")
                if (item.color != null) append(""" style="stroke:${item.color}"""")
                part(item.partId); append("/>\n")
            }
            is PolyItem -> {
                val d = pathOf(item.points, item.closed, jitter) + item.holes.joinToString("") { pathOf(it, true, jitter) }
                val fill = item.fill?.let { Colors.fill(it, style) }
                append("""<path class="r-${item.role.name}" d="$d" fill-rule="evenodd"""")
                val css = StringBuilder()
                if (fill != null) css.append("fill:$fill;")
                if (item.fill?.alpha != null && item.fill.alpha < 1) css.append("fill-opacity:${f(item.fill.alpha)};")
                when {
                    item.role == Role.SHADE && fill != null -> css.append("stroke:$fill;")
                    !item.stroke -> css.append("stroke:none;")
                    item.color != null -> css.append("stroke:${item.color};")
                }
                if (item.color != null && item.fill?.kind == FillKind.ACCENT) css.append("fill:${item.color};")
                if (css.isNotEmpty()) append(""" style="$css"""")
                part(item.partId); append("/>\n")
            }
            is CircleItem -> {
                val fill = item.fill?.let { Colors.fill(it, style) }
                append("""<circle class="r-${item.role.name}" cx="${f(item.c.x)}" cy="${f(item.c.y)}" r="${f(item.r)}"""")
                val css = StringBuilder()
                if (fill != null) css.append("fill:$fill;")
                if (item.color != null) css.append("stroke:${item.color};")
                if (css.isNotEmpty()) append(""" style="$css"""")
                part(item.partId); append("/>\n")
            }
            is TextItem -> {
                val anchor = when (item.align) { Align.START -> "start"; Align.MIDDLE -> "middle"; Align.END -> "end" }
                val color = item.color ?: style.color(item.role)
                append("""<text x="${f(item.p.x)}" y="${f(item.p.y)}" font-size="${f(item.size * 1.03)}" fill="$color" text-anchor="$anchor"""")
                if (item.bold) append(""" font-weight="bold"""")
                if (item.rotationDeg != 0.0) append(""" transform="rotate(${f(item.rotationDeg)} ${f(item.p.x)} ${f(item.p.y)})"""")
                part(item.partId)
                append(">").append(esc(item.text)).append("</text>\n")
            }
            is ImageItem -> {
                val href = images[item.ref]
                if (href != null) {
                    append("""<image x="${f(item.x)}" y="${f(item.y)}" width="${f(item.w)}" height="${f(item.h)}" preserveAspectRatio="xMidYMid meet" href="${esc(href)}" xlink:href="${esc(href)}"/>""").append('\n')
                } else {
                    append("""<rect x="${f(item.x)}" y="${f(item.y)}" width="${f(item.w)}" height="${f(item.h)}" fill="${Colors.mix(style.paper, style.ink, 0.08)}"/>""").append('\n')
                }
            }
        }
    }
}

/**
 * AutoCAD R12 (AC1009) ASCII DXF — the most widely readable DXF flavour.
 * One layer per semantic role, ISO-ish linetypes, millimetre units, y flipped to CAD convention.
 * Shading triangles and raster images are omitted so the file stays clean line work.
 */
object DxfWriter {
    private data class LayerDef(val name: String, val aci: Int, val ltype: String)

    private fun layerOf(role: Role): LayerDef = when (role) {
        Role.OUTLINE_THICK -> LayerDef("OUTLINE", 7, "CONTINUOUS")
        Role.OUTLINE_THIN -> LayerDef("OUTLINE_THIN", 7, "CONTINUOUS")
        Role.HIDDEN -> LayerDef("HIDDEN", 5, "HIDDEN")
        Role.CENTER -> LayerDef("CENTER", 1, "CENTER")
        Role.HATCH -> LayerDef("HATCH", 8, "CONTINUOUS")
        Role.DIMENSION, Role.DIM_TEXT -> LayerDef("DIMENSION", 3, "CONTINUOUS")
        Role.LEADER, Role.BALLOON, Role.BALLOON_TEXT -> LayerDef("ANNOTATION", 6, "CONTINUOUS")
        Role.FLOW, Role.FLOW_TEXT -> LayerDef("FLOW", 30, "CONTINUOUS")
        Role.BORDER, Role.FRAME -> LayerDef("FRAME", 7, "CONTINUOUS")
        Role.TABLE_LINE, Role.TABLE_HEADER, Role.TABLE_TEXT -> LayerDef("TABLE", 7, "CONTINUOUS")
        Role.NODE, Role.NODE_TEXT -> LayerDef("DIAGRAM", 4, "CONTINUOUS")
        Role.TITLE, Role.TEXT, Role.SMALL_TEXT -> LayerDef("TEXT", 7, "CONTINUOUS")
        Role.ACCENT -> LayerDef("ACCENT", 2, "CONTINUOUS")
        Role.SHADE, Role.IMAGE -> LayerDef("SHADE", 9, "CONTINUOUS")
    }

    private fun f(v: Double) = String.format(Locale.US, "%.4f", v)

    private fun dxfText(s: String) = buildString {
        for (ch in s) {
            when {
                ch.code in 32..126 -> append(ch)
                else -> append(String.format("\\U+%04X", ch.code))
            }
        }
    }

    fun write(sheet: Sheet): String {
        val sb = StringBuilder()
        fun g(code: Int, value: Any) { sb.append(code).append('\n').append(value).append('\n') }
        val h = sheet.heightMm
        fun y(v: Double) = h - v

        val items = sheet.items.filter { it.role != Role.SHADE && it !is ImageItem }
        val layers = (items.map { layerOf(it.role) } + LayerDef("0", 7, "CONTINUOUS")).distinctBy { it.name }

        g(0, "SECTION"); g(2, "HEADER")
        g(9, "\$ACADVER"); g(1, "AC1009")
        g(9, "\$INSBASE"); g(10, f(0.0)); g(20, f(0.0)); g(30, f(0.0))
        g(9, "\$EXTMIN"); g(10, f(0.0)); g(20, f(0.0)); g(30, f(0.0))
        g(9, "\$EXTMAX"); g(10, f(sheet.widthMm)); g(20, f(sheet.heightMm)); g(30, f(0.0))
        g(9, "\$LIMMIN"); g(10, f(0.0)); g(20, f(0.0))
        g(9, "\$LIMMAX"); g(10, f(sheet.widthMm)); g(20, f(sheet.heightMm))
        g(9, "\$LTSCALE"); g(40, f(1.0))
        g(9, "\$MEASUREMENT"); g(70, 1)
        // R12 predates $INSUNITS, but current readers (AutoCAD, LibreCAD, ezdxf) honour it: 4 = mm.
        g(9, "\$INSUNITS"); g(70, 4)
        g(0, "ENDSEC")

        g(0, "SECTION"); g(2, "TABLES")
        g(0, "TABLE"); g(2, "LTYPE"); g(70, 3)
        g(0, "LTYPE"); g(2, "CONTINUOUS"); g(70, 0); g(3, "Solid line"); g(72, 65); g(73, 0); g(40, f(0.0))
        g(0, "LTYPE"); g(2, "HIDDEN"); g(70, 0); g(3, "Hidden __ __ __"); g(72, 65); g(73, 2); g(40, f(4.5)); g(49, f(3.0)); g(49, f(-1.5))
        g(0, "LTYPE"); g(2, "CENTER"); g(70, 0); g(3, "Center ____ _ ____"); g(72, 65); g(73, 4); g(40, f(12.0))
        g(49, f(8.0)); g(49, f(-1.5)); g(49, f(1.0)); g(49, f(-1.5))
        g(0, "ENDTAB")
        g(0, "TABLE"); g(2, "LAYER"); g(70, layers.size)
        for (l in layers) { g(0, "LAYER"); g(2, l.name); g(70, 0); g(62, l.aci); g(6, l.ltype) }
        g(0, "ENDTAB")
        g(0, "TABLE"); g(2, "STYLE"); g(70, 1)
        g(0, "STYLE"); g(2, "STANDARD"); g(70, 0); g(40, f(0.0)); g(41, f(1.0)); g(50, f(0.0)); g(71, 0); g(42, f(2.5)); g(3, "txt"); g(4, "")
        g(0, "ENDTAB")
        g(0, "ENDSEC")

        g(0, "SECTION"); g(2, "ENTITIES")
        for (item in items) {
            val layer = layerOf(item.role).name
            when (item) {
                is LineItem -> {
                    g(0, "LINE"); g(8, layer)
                    g(10, f(item.a.x)); g(20, f(y(item.a.y))); g(30, f(0.0))
                    g(11, f(item.b.x)); g(21, f(y(item.b.y))); g(31, f(0.0))
                }
                is PolyItem -> {
                    val filledTriangle = item.points.size == 3 && item.fill?.kind in setOf(FillKind.INK, FillKind.ACCENT)
                    if (filledTriangle) {
                        val (a, b, c) = item.points
                        g(0, "SOLID"); g(8, layer)
                        g(10, f(a.x)); g(20, f(y(a.y))); g(30, f(0.0))
                        g(11, f(b.x)); g(21, f(y(b.y))); g(31, f(0.0))
                        g(12, f(c.x)); g(22, f(y(c.y))); g(32, f(0.0))
                        g(13, f(c.x)); g(23, f(y(c.y))); g(33, f(0.0))
                    } else {
                        for (ring in listOf(item.points) + item.holes) {
                            if (ring.size < 2) continue
                            g(0, "POLYLINE"); g(8, layer); g(66, 1); g(10, f(0.0)); g(20, f(0.0)); g(30, f(0.0)); g(70, if (item.closed || ring !== item.points) 1 else 0)
                            for (p in ring) { g(0, "VERTEX"); g(8, layer); g(10, f(p.x)); g(20, f(y(p.y))); g(30, f(0.0)) }
                            g(0, "SEQEND"); g(8, layer)
                        }
                    }
                }
                is CircleItem -> {
                    g(0, "CIRCLE"); g(8, layer); g(10, f(item.c.x)); g(20, f(y(item.c.y))); g(30, f(0.0)); g(40, f(item.r))
                }
                is TextItem -> {
                    if (item.text.isBlank()) continue
                    g(0, "TEXT"); g(8, layer)
                    g(10, f(item.p.x)); g(20, f(y(item.p.y))); g(30, f(0.0))
                    g(40, f(item.size)); g(1, dxfText(item.text))
                    if (item.rotationDeg != 0.0) g(50, f(-item.rotationDeg))
                    val halign = when (item.align) { Align.START -> 0; Align.MIDDLE -> 1; Align.END -> 2 }
                    if (halign != 0) { g(72, halign); g(11, f(item.p.x)); g(21, f(y(item.p.y))); g(31, f(0.0)) }
                }
                is ImageItem -> Unit
            }
        }
        g(0, "ENDSEC")
        g(0, "EOF")
        return sb.toString()
    }
}
