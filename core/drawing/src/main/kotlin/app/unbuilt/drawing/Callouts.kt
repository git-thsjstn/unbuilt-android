package app.unbuilt.drawing

/**
 * Places labels in two columns beside a view so leaders do not cross within a column.
 * Shared by drawing balloons, the annotated-photo sheet and the in-app overlay.
 */
object Callouts {
    data class Request(val id: String, val anchor: Pt)
    data class Placed(val id: String, val anchor: Pt, val label: Pt, val left: Boolean)

    fun layout(
        requests: List<Request>,
        leftX: Double,
        rightX: Double,
        top: Double,
        bottom: Double,
        centerX: Double,
        maxSpacing: Double = 8.0,
    ): List<Placed> {
        if (requests.isEmpty()) return emptyList()
        val sorted = requests.sortedBy { it.anchor.x }
        var left = requests.filter { it.anchor.x < centerX }
        var right = requests.filter { it.anchor.x >= centerX }
        // Rebalance so neither column holds more than ~60 % of labels.
        val limit = (requests.size * 0.6).toInt().coerceAtLeast(1)
        if (left.size > limit) { left = sorted.take(limit); right = sorted.drop(limit) }
        if (right.size > limit) { right = sorted.takeLast(limit); left = sorted.dropLast(limit) }
        return column(left, leftX, top, bottom, maxSpacing, true) + column(right, rightX, top, bottom, maxSpacing, false)
    }

    /**
     * Places one column of labels as close to their anchors as the spacing allows. Minimising the
     * squared vertical offset under a minimum gap is an isotonic regression on y − i·gap, solved by
     * pool-adjacent-violators, so a crowded cluster of labels stays centred on its anchors instead
     * of spilling downward.
     */
    private fun column(items: List<Request>, x: Double, top: Double, bottom: Double, maxSpacing: Double, left: Boolean): List<Placed> {
        if (items.isEmpty()) return emptyList()
        val ordered = items.sortedBy { it.anchor.y }
        val n = ordered.size
        val spacing = if (n == 1) maxSpacing else minOf(maxSpacing, (bottom - top) / (n - 1))
        val values = DoubleArray(n)
        val weights = IntArray(n)
        var blocks = 0
        for (i in 0 until n) {
            values[blocks] = ordered[i].anchor.y - i * spacing
            weights[blocks] = 1
            blocks++
            while (blocks > 1 && values[blocks - 2] > values[blocks - 1]) {
                val w = weights[blocks - 2] + weights[blocks - 1]
                values[blocks - 2] = (values[blocks - 2] * weights[blocks - 2] + values[blocks - 1] * weights[blocks - 1]) / w
                weights[blocks - 2] = w
                blocks--
            }
        }
        val lo = top
        val hi = maxOf(top, bottom - (n - 1) * spacing)
        val ys = DoubleArray(n)
        var k = 0
        for (b in 0 until blocks) repeat(weights[b]) { ys[k] = values[b].coerceIn(lo, hi) + k * spacing; k++ }
        return ordered.mapIndexed { i, r -> Placed(r.id, r.anchor, Pt(x, ys[i]), left) }
    }
}

object TextWrap {
    fun wrap(text: String, size: Double, maxWidth: Double): List<String> {
        val maxChars = (maxWidth / (size * TextMetrics.ADVANCE)).toInt().coerceAtLeast(4)
        val out = mutableListOf<String>()
        for (para in text.split('\n')) {
            var line = StringBuilder()
            for (word in para.split(' ').filter { it.isNotEmpty() }) {
                if (line.isEmpty()) line.append(word)
                else if (line.length + 1 + word.length <= maxChars) line.append(' ').append(word)
                else { out += line.toString(); line = StringBuilder(word) }
                while (line.length > maxChars) { out += line.substring(0, maxChars); line = StringBuilder(line.substring(maxChars)) }
            }
            if (line.isNotEmpty()) out += line.toString()
        }
        return out
    }
}
