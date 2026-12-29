package app.unbuilt.drawing

import kotlin.math.max
import kotlin.math.min

/**
 * Small layered ("Sugiyama-lite") graph layout for flow diagrams, top to bottom.
 *
 * 1. Cycles are broken by reversing DFS back edges.
 * 2. Nodes are ranked by longest path; long edges get dummy points in each layer they cross.
 * 3. Layer order is improved with a few barycentre sweeps.
 * 4. Layers wider than the region wrap onto extra rows.
 */
object LayeredLayout {

    class Result(
        val centers: Map<String, Pt>,
        /** Polyline per (from, to) edge, from the source centre to the target centre via dummy points. */
        val routes: Map<Pair<String, String>, List<Pt>>,
        val nodeW: Double,
        val nodeH: Double,
    )

    fun compute(ids: List<String>, edges: List<Pair<String, String>>, region: Rect, maxNodeW: Double, nodeH: Double): Result {
        val nodes = ids.distinct()
        val valid = edges.filter { it.first != it.second && it.first in nodes && it.second in nodes }

        // 1. Break cycles.
        val out = nodes.associateWith { n -> valid.filter { it.first == n }.map { it.second }.distinct() }
        val state = HashMap<String, Int>() // 0 new, 1 on stack, 2 done
        val reversed = HashSet<Pair<String, String>>()
        fun dfs(n: String) {
            state[n] = 1
            for (m in out.getValue(n)) {
                when (state[m] ?: 0) {
                    0 -> dfs(m)
                    1 -> reversed += n to m
                }
            }
            state[n] = 2
        }
        for (n in nodes) if ((state[n] ?: 0) == 0) dfs(n)
        val dag = valid.map { if (it in reversed) it.second to it.first else it }.distinct()

        // 2. Longest-path ranking.
        val rank = HashMap<String, Int>().apply { nodes.forEach { put(it, 0) } }
        repeat(nodes.size) {
            var changed = false
            for ((a, b) in dag) if (rank.getValue(b) < rank.getValue(a) + 1) { rank[b] = rank.getValue(a) + 1; changed = true }
            if (!changed) return@repeat
        }

        // Pull sources down next to their first successor, which shortens edges and narrows layer 0.
        val hasIncoming = dag.map { it.second }.toSet()
        for (n in nodes) {
            if (n in hasIncoming) continue
            val succ = dag.filter { it.first == n }.map { rank.getValue(it.second) }
            if (succ.isNotEmpty()) rank[n] = succ.min() - 1
        }

        // Virtual graph with dummies so every edge spans one layer.
        val layerOf = HashMap<String, Int>(rank)
        val chains = HashMap<Pair<String, String>, List<String>>()
        val vEdges = ArrayList<Pair<String, String>>()
        for ((a, b) in dag) {
            val chain = ArrayList<String>().apply { add(a) }
            for (r in rank.getValue(a) + 1 until rank.getValue(b)) {
                val d = "\u0000$a>$b#$r"
                layerOf[d] = r
                chain += d
            }
            chain += b
            chains[a to b] = chain
            for (i in 0 until chain.lastIndex) vEdges += chain[i] to chain[i + 1]
        }
        val layerCount = (layerOf.values.maxOrNull() ?: 0) + 1
        val layers = MutableList(layerCount) { ArrayList<String>() }
        // Initial order: input order, so the spec's ordering is respected when there are no edges.
        for (n in nodes) layers[layerOf.getValue(n)] += n
        for ((_, chain) in chains) for (d in chain.subList(1, chain.size - 1)) layers[layerOf.getValue(d)] += d

        // 3. Barycentre sweeps.
        val up = vEdges.groupBy({ it.second }, { it.first })
        val down = vEdges.groupBy({ it.first }, { it.second })
        fun sweep(range: IntProgression, nbrs: Map<String, List<String>>, adjacent: (Int) -> Int) {
            for (l in range) {
                val ref = layers[adjacent(l)].withIndex().associate { it.value to it.index.toDouble() }
                val cur = layers[l]
                val bary = cur.withIndex().associate { (i, n) ->
                    val ps = nbrs[n].orEmpty().mapNotNull { ref[it] }
                    n to if (ps.isEmpty()) i.toDouble() else ps.average()
                }
                cur.sortBy { bary.getValue(it) }
            }
        }
        repeat(4) {
            if (layerCount > 1) {
                sweep(1 until layerCount, up) { it - 1 }
                sweep(layerCount - 2 downTo 0, down) { it + 1 }
            }
        }

        // 4. Geometry. Wrap wide layers onto extra rows.
        val gap = 4.0
        val minW = 22.0
        val perRow = max(1, ((region.width + gap) / (minW + gap)).toInt())
        val rows = ArrayList<List<String>>()
        for (layer in layers) layer.chunked(perRow).forEach { rows += it }
        val widest = rows.maxOf { row -> row.count { !it.startsWith('\u0000') } + row.count { it.startsWith('\u0000') } * 0.3 }
        val nodeW = min(maxNodeW, (region.width - gap * (widest - 1)) / widest).coerceAtLeast(minW.coerceAtMost(region.width))
        val rowPitch = min(nodeH + 18.0, (region.height - nodeH) / max(1, rows.size - 1).toDouble())
        val usedH = nodeH + rowPitch * (rows.size - 1)
        val top = region.top + (region.height - usedH) / 2 + nodeH / 2

        val centers = HashMap<String, Pt>()
        rows.forEachIndexed { ri, row ->
            val widths = row.map { if (it.startsWith('\u0000')) nodeW * 0.3 else nodeW }
            val total = widths.sum() + gap * (row.size - 1)
            val scale = if (total > region.width) region.width / total else 1.0
            var x = region.cx - total * scale / 2
            row.forEachIndexed { i, n ->
                centers[n] = Pt(x + widths[i] * scale / 2, top + ri * rowPitch)
                x += (widths[i] + gap) * scale
            }
        }

        val routes = HashMap<Pair<String, String>, List<Pt>>()
        for (e in valid) {
            val flipped = e in reversed
            val key = if (flipped) e.second to e.first else e
            val chain = chains[key] ?: continue
            val pts = chain.map { centers.getValue(it) }
            routes[e] = if (flipped) pts.reversed() else pts
        }
        return Result(centers.filterKeys { !it.startsWith('\u0000') }, routes, nodeW, nodeH)
    }
}
