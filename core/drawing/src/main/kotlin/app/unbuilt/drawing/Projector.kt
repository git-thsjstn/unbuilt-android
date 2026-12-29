package app.unbuilt.drawing

import app.unbuilt.mesh.Detail
import app.unbuilt.mesh.MeshData
import app.unbuilt.mesh.MeshFactory
import app.unbuilt.mesh.Rotation
import app.unbuilt.model.Part
import app.unbuilt.model.Shape
import app.unbuilt.model.Teardown
import app.unbuilt.model.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * An orthographic view direction. [right] and [up] span the picture plane; [toViewer]
 * points from the subject toward the observer (larger depth = closer).
 */
data class View(val right: Vec3, val up: Vec3, val toViewer: Vec3) {
    fun u(p: Vec3) = p.dot(right)
    fun v(p: Vec3) = p.dot(up)
    fun depth(p: Vec3) = p.dot(toViewer)

    companion object {
        /** Front: looking at the subject from +Z. */
        val FRONT = View(Vec3(1.0, 0.0, 0.0), Vec3(0.0, 1.0, 0.0), Vec3(0.0, 0.0, 1.0))
        /** Looking from +X (right side view, third-angle convention). */
        val RIGHT = View(Vec3(0.0, 0.0, -1.0), Vec3(0.0, 1.0, 0.0), Vec3(1.0, 0.0, 0.0))
        /** Looking from −X (left side view, placed on the right in first-angle projection). */
        val LEFT = View(Vec3(0.0, 0.0, 1.0), Vec3(0.0, 1.0, 0.0), Vec3(-1.0, 0.0, 0.0))
        /** Isometric from the +X +Y +Z octant. */
        val ISO = View(
            Vec3(1 / sqrt(2.0), 0.0, -1 / sqrt(2.0)),
            Vec3(-1 / sqrt(6.0), 2 / sqrt(6.0), -1 / sqrt(6.0)),
            Vec3(1 / sqrt(3.0), 1 / sqrt(3.0), 1 / sqrt(3.0)),
        )
    }
}

/** A part prepared for 2D drawing: its subject-space mesh plus derived silhouettes. */
class ProjectedPart(val part: Part, val mesh: MeshData, val view: View, private val outlineMesh: MeshData = mesh) {
    val outline: List<Pt> by lazy {
        Geometry2D.convexHull((0 until outlineMesh.vertexCount).map { outlineMesh.position(it).let { p -> Pt(view.u(p), view.v(p)) } })
    }
    val depthRange: ClosedFloatingPointRange<Double> by lazy {
        var lo = Double.MAX_VALUE; var hi = -Double.MAX_VALUE
        for (i in 0 until mesh.vertexCount) { val d = view.depth(mesh.position(i)); lo = minOf(lo, d); hi = maxOf(hi, d) }
        if (lo > hi) 0.0..0.0 else lo..hi
    }
    val centerDepth: Double get() = (depthRange.start + depthRange.endInclusive) / 2

    /** Hole polygon (view units) for rings seen face-on, e.g. a torus or a washer. */
    val hole: List<Pt>? by lazy {
        if (part.shape != Shape.TORUS) return@lazy null
        val rot = Rotation.matrix(part.rotationDeg)
        val axis = Rotation.apply(rot, Vec3(0.0, 1.0, 0.0))
        if (abs(axis.dot(view.toViewer)) < 0.85) return@lazy null
        val s = part.sizeMm
        val rx = s.x / 2 - s.y; val rz = s.z / 2 - s.y
        if (rx <= 0 || rz <= 0) return@lazy null
        (0 until 40).map {
            val a = 2 * PI * it / 40
            val p = Rotation.apply(rot, Vec3(rx * cos(a), 0.0, rz * sin(a))) + part.positionMm
            Pt(view.u(p), view.v(p))
        }
    }

    /** Front-facing triangles with a flat-shading factor, for shaded illustration views. */
    fun shadedTriangles(light: Vec3 = Vec3(-0.35, 0.8, 0.55).normalized()): List<Triple<List<Pt>, Double, Double>> {
        val out = ArrayList<Triple<List<Pt>, Double, Double>>()
        for (t in 0 until mesh.triangleCount) {
            val a = mesh.position(mesh.indices[t * 3]); val b = mesh.position(mesh.indices[t * 3 + 1]); val c = mesh.position(mesh.indices[t * 3 + 2])
            val n = cross(b - a, c - a).normalized()
            if (n.dot(view.toViewer) <= 0.0) continue
            val shade = 0.55 + 0.45 * maxOf(0.0, n.dot(light))
            val depth = (view.depth(a) + view.depth(b) + view.depth(c)) / 3
            out += Triple(listOf(Pt(view.u(a), view.v(a)), Pt(view.u(b), view.v(b)), Pt(view.u(c), view.v(c))), shade, depth)
        }
        return out
    }

    companion object {
        fun cross(a: Vec3, b: Vec3) = Vec3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)

        fun of(t: Teardown, view: View, explodeFactor: Double = 0.0, detail: Detail = Detail.MEDIUM): List<ProjectedPart> =
            t.parts.map { p ->
                val offset = p.explode * (t.envelope.maxMm * explodeFactor)
                ProjectedPart(
                    p,
                    MeshFactory.forPartInSubject(p, detail).translated(offset),
                    view,
                    MeshFactory.forPartInSubject(p, Detail.HIGH).translated(offset),
                )
            }
    }
}

/** Maps view coordinates (mm, y up) onto the sheet (mm, y down) at a given scale. */
data class SheetMapping(val scale: Double, val originX: Double, val originY: Double, val cu: Double, val cv: Double) {
    fun map(p: Pt) = Pt(originX + (p.x - cu) * scale, originY - (p.y - cv) * scale)
    fun map(poly: List<Pt>) = poly.map(::map)

    companion object {
        /** Centres the view-space [bounds] (y up) inside the sheet rectangle [target]. */
        fun fit(bounds: Rect, target: Rect, scale: Double) =
            SheetMapping(scale, target.cx, target.cy, bounds.cx, bounds.cy)
    }
}
