package app.unbuilt.drawing

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Picks one leader anchor per drawn part. A plain centroid puts every concentric part (a watch's
 * case, bezel, dial and caseback) on the same spot, so their leaders fan out from one dot. Instead
 * each part samples points inside its outline (outside its holes), prefers points no nearer part
 * covers, and keeps a distance from anchors already chosen while staying near its own centre.
 */
object VisibleAnchors {

    /** A part as drawn: [holes] are see-through, and a [fixed] anchor is kept as given. */
    data class Region(val id: String, val outline: List<Pt>, val holes: List<List<Pt>> = emptyList(), val fixed: Pt? = null)

    /** [paintOrder] runs far to near: a part is occluded only by parts that come after it. */
    fun pick(paintOrder: List<ProjectedPart>, grid: Int = 9): Map<String, Pt> =
        pickRegions(paintOrder.map { Region(it.part.id, it.outline, listOfNotNull(it.hole)) }, grid)

    fun pickRegions(paintOrder: List<Region>, grid: Int = 9): Map<String, Pt> {
        if (paintOrder.isEmpty()) return emptyMap()
        val bounds = Rect.of(paintOrder.flatMap { it.outline })
        val reach = 0.12 * hypot(bounds.width, bounds.height)

        fun covers(r: Region, p: Pt) = r.outline.size >= 3 && Geometry2D.contains(r.outline, p) && r.holes.none { it.size >= 3 && Geometry2D.contains(it, p) }

        class Candidates(val region: Region, val centre: Pt, val pool: List<Pt>, val visible: Int, val area: Double)

        val chosen = LinkedHashMap<String, Pt>()
        for (r in paintOrder) if (r.fixed != null) chosen[r.id] = r.fixed

        val free = paintOrder.mapIndexedNotNull { i, r ->
            if (r.fixed != null) return@mapIndexedNotNull null
            val centre = Geometry2D.centroid(r.outline)
            if (r.outline.size < 3) return@mapIndexedNotNull Candidates(r, centre, listOf(centre), 0, 0.0)
            val box = Rect.of(r.outline)
            val inside = ArrayList<Pt>()
            if (covers(r, centre)) inside += centre
            for (gx in 0 until grid) for (gy in 0 until grid) {
                val p = Pt(box.left + box.width * (gx + 0.5) / grid, box.top + box.height * (gy + 0.5) / grid)
                if (covers(r, p)) inside += p
            }
            if (inside.isEmpty()) inside += centre
            val nearer = paintOrder.subList(i + 1, paintOrder.size)
            val visible = inside.filter { p -> nearer.none { covers(it, p) } }
            Candidates(r, centre, visible.ifEmpty { inside }, visible.size, abs(Geometry2D.area(r.outline)))
        }

        // Most constrained parts choose first so small or mostly hidden ones keep their only good spot.
        for (c in free.sortedWith(compareBy({ it.visible }, { it.area }))) {
            var best = c.pool.first()
            var bestScore = Double.NEGATIVE_INFINITY
            for (p in c.pool) {
                val gap = chosen.values.minOfOrNull { it.dist(p) } ?: reach
                val score = min(gap, reach) - 0.25 * p.dist(c.centre)
                if (score > bestScore) { bestScore = score; best = p }
            }
            chosen[c.region.id] = best
        }
        return paintOrder.associate { it.id to chosen.getValue(it.id) }
    }
}
