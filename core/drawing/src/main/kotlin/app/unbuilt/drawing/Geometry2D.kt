package app.unbuilt.drawing

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class Rect(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width get() = right - left
    val height get() = bottom - top
    val cx get() = (left + right) / 2
    val cy get() = (top + bottom) / 2
    fun inset(d: Double) = Rect(left + d, top + d, right - d, bottom - d)
    fun contains(p: Pt) = p.x in left..right && p.y in top..bottom

    companion object {
        fun of(points: Iterable<Pt>): Rect {
            var l = Double.MAX_VALUE; var t = Double.MAX_VALUE; var r = -Double.MAX_VALUE; var b = -Double.MAX_VALUE
            for (p in points) { l = min(l, p.x); t = min(t, p.y); r = max(r, p.x); b = max(b, p.y) }
            return if (l > r) Rect(0.0, 0.0, 0.0, 0.0) else Rect(l, t, r, b)
        }
    }
}

object Geometry2D {

    /** Andrew's monotone chain. Returns counter-clockwise hull (in y-up terms) without repeating the first point. */
    fun convexHull(points: List<Pt>): List<Pt> {
        val pts = points.distinctBy { (it.x * 1e4).toLong() to (it.y * 1e4).toLong() }.sortedWith(compareBy({ it.x }, { it.y }))
        if (pts.size < 3) return pts
        fun cross(o: Pt, a: Pt, b: Pt) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)
        val lower = ArrayList<Pt>()
        for (p in pts) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0) lower.removeAt(lower.size - 1)
            lower += p
        }
        val upper = ArrayList<Pt>()
        for (p in pts.asReversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0) upper.removeAt(upper.size - 1)
            upper += p
        }
        lower.removeAt(lower.size - 1); upper.removeAt(upper.size - 1)
        return lower + upper
    }

    fun area(poly: List<Pt>): Double {
        var a = 0.0
        for (i in poly.indices) { val p = poly[i]; val q = poly[(i + 1) % poly.size]; a += p.x * q.y - q.x * p.y }
        return a / 2
    }

    fun centroid(poly: List<Pt>): Pt {
        if (poly.isEmpty()) return Pt(0.0, 0.0)
        val a = area(poly)
        if (abs(a) < 1e-9) return Pt(poly.sumOf { it.x } / poly.size, poly.sumOf { it.y } / poly.size)
        var cx = 0.0; var cy = 0.0
        for (i in poly.indices) {
            val p = poly[i]; val q = poly[(i + 1) % poly.size]
            val f = p.x * q.y - q.x * p.y
            cx += (p.x + q.x) * f; cy += (p.y + q.y) * f
        }
        return Pt(cx / (6 * a), cy / (6 * a))
    }

    /** Even-odd point-in-polygon test; works for any simple polygon. */
    fun contains(poly: List<Pt>, p: Pt): Boolean {
        var inside = false
        var j = poly.size - 1
        for (i in poly.indices) {
            val a = poly[i]; val b = poly[j]
            if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
            j = i
        }
        return inside
    }

    fun ellipse(c: Pt, rx: Double, ry: Double, segments: Int = 48): List<Pt> =
        (0 until segments).map { val a = 2 * PI * it / segments; Pt(c.x + rx * cos(a), c.y + ry * sin(a)) }

    /** Scales a polygon about its centroid. */
    fun scaleAbout(poly: List<Pt>, k: Double, c: Pt = centroid(poly)): List<Pt> = poly.map { c + (it - c) * k }

    /** Polygon offset approximated by scaling so that the smaller half-extent shrinks by [d]. */
    fun inset(poly: List<Pt>, d: Double): List<Pt>? {
        val r = Rect.of(poly)
        val half = min(r.width, r.height) / 2
        if (half <= d) return null
        return scaleAbout(poly, (half - d) / half)
    }

    /**
     * Parallel hatch lines filling [outer] minus [holes] (even-odd rule),
     * at [angleDeg] with [spacing] mm between lines.
     */
    fun hatch(outer: List<Pt>, holes: List<List<Pt>>, angleDeg: Double, spacing: Double): List<Pair<Pt, Pt>> {
        if (outer.size < 3 || spacing <= 0) return emptyList()
        val a = Math.toRadians(angleDeg)
        val ca = cos(a); val sa = sin(a)
        fun rot(p: Pt) = Pt(p.x * ca + p.y * sa, -p.x * sa + p.y * ca)
        fun unrot(p: Pt) = Pt(p.x * ca - p.y * sa, p.x * sa + p.y * ca)
        val rings = (listOf(outer) + holes).map { r -> r.map(::rot) }
        val ys = rings.flatten().map { it.y }
        val y0 = floor(ys.min() / spacing) * spacing
        val out = ArrayList<Pair<Pt, Pt>>()
        var y = y0 + spacing / 2
        while (y < ys.max()) {
            val xs = ArrayList<Double>()
            for (ring in rings) for (i in ring.indices) {
                val p = ring[i]; val q = ring[(i + 1) % ring.size]
                if ((p.y <= y && q.y > y) || (q.y <= y && p.y > y)) {
                    xs += p.x + (y - p.y) / (q.y - p.y) * (q.x - p.x)
                }
            }
            xs.sort()
            var i = 0
            while (i + 1 < xs.size) {
                if (xs[i + 1] - xs[i] > 1e-6) out += unrot(Pt(xs[i], y)) to unrot(Pt(xs[i + 1], y))
                i += 2
            }
            y += spacing
        }
        return out
    }

    /** Arrowhead polygon at [tip] pointing away from [from]. */
    fun arrowHead(from: Pt, tip: Pt, length: Double = 2.5, halfWidth: Double = 0.8): List<Pt> {
        val d = tip - from
        val len = kotlin.math.hypot(d.x, d.y).coerceAtLeast(1e-9)
        val ux = d.x / len; val uy = d.y / len
        val base = Pt(tip.x - ux * length, tip.y - uy * length)
        return listOf(tip, Pt(base.x - uy * halfWidth, base.y + ux * halfWidth), Pt(base.x + uy * halfWidth, base.y - ux * halfWidth))
    }
}
