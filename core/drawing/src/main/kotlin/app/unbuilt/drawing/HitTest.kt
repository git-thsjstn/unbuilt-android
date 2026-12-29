package app.unbuilt.drawing

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Finds which part is under a point on a sheet (sheet mm), topmost first. */
object HitTest {

    fun partAt(sheet: Sheet, p: Pt, slop: Double = 1.2): String? {
        for (item in sheet.items.asReversed()) {
            val id = item.partId ?: continue
            if (hits(item, p, slop)) return id
        }
        return null
    }

    fun hits(item: Item, p: Pt, slop: Double): Boolean = when (item) {
        is PolyItem ->
            if (item.closed && item.points.size >= 3) inPolygon(p, item.points) && item.holes.none { inPolygon(p, it) }
            else item.points.zipWithNext().any { (a, b) -> distToSegment(p, a, b) <= slop }
        is LineItem -> distToSegment(p, item.a, item.b) <= slop
        is CircleItem -> p.dist(item.c) <= item.r + slop
        is TextItem -> {
            val w = TextMetrics.width(item.text, item.size)
            val left = when (item.align) { Align.START -> item.p.x; Align.MIDDLE -> item.p.x - w / 2; Align.END -> item.p.x - w }
            p.x in left - slop..left + w + slop && p.y in item.p.y - item.size * 1.2 - slop..item.p.y + slop
        }
        is ImageItem -> false
    }

    /** Even-odd point-in-polygon test. */
    fun inPolygon(p: Pt, poly: List<Pt>): Boolean {
        var inside = false
        var j = poly.lastIndex
        for (i in poly.indices) {
            val a = poly[i]; val b = poly[j]
            if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
            j = i
        }
        return inside
    }

    fun distToSegment(p: Pt, a: Pt, b: Pt): Double {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        if (len2 < 1e-12) return p.dist(a)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / len2).coerceIn(0.0, 1.0)
        return p.dist(Pt(a.x + t * dx, a.y + t * dy))
    }

    /** Bounding box of everything drawn for [partId] (sheet mm), or null if the part isn't on the sheet. */
    fun boundsOf(sheet: Sheet, partId: String): Rect? {
        var l = Double.MAX_VALUE; var t = Double.MAX_VALUE; var r = -Double.MAX_VALUE; var b = -Double.MAX_VALUE
        var any = false
        fun add(x: Double, y: Double) { l = min(l, x); t = min(t, y); r = max(r, x); b = max(b, y); any = true }
        for (item in sheet.items) {
            if (item.partId != partId) continue
            when (item) {
                is PolyItem -> if (item.role != Role.LEADER) item.points.forEach { add(it.x, it.y) }
                is CircleItem -> if (item.role == Role.OUTLINE_THICK || item.role == Role.OUTLINE_THIN) { add(item.c.x - item.r, item.c.y - item.r); add(item.c.x + item.r, item.c.y + item.r) }
                else -> Unit
            }
        }
        return if (any && abs(r - l) + abs(b - t) > 0) Rect(l, t, r, b) else null
    }
}
