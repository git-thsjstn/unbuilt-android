package app.unbuilt.model

import kotlin.math.max

/**
 * Cleans up model output so downstream geometry never sees impossible values:
 * unique ids, existing parents, positive sizes, parts kept within the envelope,
 * usable colours and non-zero explode directions.
 */
object TeardownValidator {

    data class Result(val teardown: Teardown, val warnings: List<String>)

    private val hex = Regex("^#[0-9A-Fa-f]{6}$")

    fun clean(input: Teardown): Result {
        val warnings = mutableListOf<String>()
        val env = input.envelope.let {
            Envelope(
                widthMm = it.widthMm.positiveOr(100.0),
                heightMm = it.heightMm.positiveOr(100.0),
                depthMm = it.depthMm.positiveOr(100.0),
                source = it.source,
                tolerancePct = it.tolerancePct.coerceIn(0.0, 100.0),
            )
        }

        val seen = HashSet<String>()
        val parts = input.parts.mapIndexed { i, p ->
            var id = p.id.trim().ifEmpty { "part_${i + 1}" }.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            while (!seen.add(id)) id += "_${i + 1}"
            p.copy(id = id)
        }.toMutableList()

        val ids = parts.map { it.id }.toSet()
        val half = Vec3(env.widthMm / 2, env.heightMm / 2, env.depthMm / 2)
        val slack = 1.0 + env.tolerancePct / 100.0

        for (i in parts.indices) {
            var p = parts[i]
            if (p.parentId.isNotEmpty() && (p.parentId !in ids || p.parentId == p.id)) {
                warnings += "Part ${p.id}: unknown parent '${p.parentId}' cleared"
                p = p.copy(parentId = "")
            }
            val size = Vec3(
                p.sizeMm.x.positiveOr(env.widthMm * 0.1).coerceAtMost(env.widthMm * slack),
                p.sizeMm.y.positiveOr(env.heightMm * 0.1).coerceAtMost(env.heightMm * slack),
                p.sizeMm.z.positiveOr(env.depthMm * 0.1).coerceAtMost(env.depthMm * slack),
            )
            if (size != p.sizeMm) warnings += "Part ${p.id}: size adjusted to fit envelope"
            val pos = Vec3(
                p.positionMm.x.finiteOr(0.0).coerceIn(-half.x * slack, half.x * slack),
                p.positionMm.y.finiteOr(0.0).coerceIn(-half.y * slack, half.y * slack),
                p.positionMm.z.finiteOr(0.0).coerceIn(-half.z * slack, half.z * slack),
            )
            val rot = Vec3(p.rotationDeg.x.finiteOr(0.0) % 360, p.rotationDeg.y.finiteOr(0.0) % 360, p.rotationDeg.z.finiteOr(0.0) % 360)
            var explode = p.explode.let { Vec3(it.x.finiteOr(0.0), it.y.finiteOr(0.0), it.z.finiteOr(0.0)) }
            if (explode.length() < 1e-6) {
                // Derive an outward direction from the part's position; parts at the centre stay put.
                val dir = Vec3(pos.x / max(half.x, 1.0), pos.y / max(half.y, 1.0), pos.z / max(half.z, 1.0))
                explode = if (dir.length() < 0.05) Vec3.ZERO else dir.normalized() * 0.35
            }
            if (explode.length() > 3.0) explode = explode.normalized() * 3.0
            val color = if (hex.matches(p.color)) p.color.uppercase() else DEFAULT_COLORS[i % DEFAULT_COLORS.size]
            parts[i] = p.copy(
                sizeMm = size,
                positionMm = pos,
                rotationDeg = rot,
                explode = explode,
                color = color,
                wallMm = if (p.isShell) p.wallMm.coerceIn(0.0, minOf(size.x, size.y, size.z) / 2) else 0.0,
                confidence = p.confidence.coerceIn(0.0, 1.0),
                massG = p.massG.coerceAtLeast(0.0),
            )
        }

        val flows = input.flows.filter { it.from in ids && it.to in ids && it.from != it.to }
        if (flows.size != input.flows.size) warnings += "${input.flows.size - flows.size} flow(s) referencing unknown parts removed"
        if (parts.isEmpty()) warnings += "No parts returned"

        return Result(
            input.copy(
                schemaVersion = Teardown.SCHEMA_VERSION,
                envelope = env,
                parts = parts,
                flows = flows,
                subject = input.subject.copy(confidence = input.subject.confidence.coerceIn(0.0, 1.0)),
            ),
            warnings,
        )
    }

    /** Scale every part so the teardown fits a newly measured envelope (e.g. from AR). */
    fun rescaleTo(t: Teardown, measured: Envelope): Teardown {
        val sx = measured.widthMm / t.envelope.widthMm
        val sy = measured.heightMm / t.envelope.heightMm
        val sz = measured.depthMm / t.envelope.depthMm
        if (listOf(sx, sy, sz).any { !it.isFinite() || it <= 0 }) return t
        return t.copy(
            envelope = measured,
            parts = t.parts.map {
                it.copy(
                    sizeMm = Vec3(it.sizeMm.x * sx, it.sizeMm.y * sy, it.sizeMm.z * sz),
                    positionMm = Vec3(it.positionMm.x * sx, it.positionMm.y * sy, it.positionMm.z * sz),
                    wallMm = it.wallMm * minOf(sx, sy, sz),
                )
            },
        )
    }

    private fun Double.positiveOr(d: Double) = if (isFinite() && this > 0) this else d
    private fun Double.finiteOr(d: Double) = if (isFinite()) this else d

    val DEFAULT_COLORS = listOf(
        "#5B8DEF", "#F2994A", "#27AE60", "#EB5757", "#9B51E0", "#2D9CDB",
        "#F2C94C", "#6FCF97", "#BB6BD9", "#56CCF2", "#828282", "#E0A96D",
    )
}
