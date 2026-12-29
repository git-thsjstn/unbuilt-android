package app.unbuilt.mesh

import app.unbuilt.model.Part
import app.unbuilt.model.Shape
import app.unbuilt.model.Teardown
import app.unbuilt.model.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/** Indexed triangle mesh. Positions and normals are packed xyz triples, in millimetres. */
class MeshData(val positions: FloatArray, val normals: FloatArray, val indices: IntArray) {
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3

    fun position(i: Int) = Vec3(positions[i * 3].toDouble(), positions[i * 3 + 1].toDouble(), positions[i * 3 + 2].toDouble())
    fun normal(i: Int) = Vec3(normals[i * 3].toDouble(), normals[i * 3 + 1].toDouble(), normals[i * 3 + 2].toDouble())

    fun bounds(): Pair<Vec3, Vec3> {
        if (vertexCount == 0) return Vec3.ZERO to Vec3.ZERO
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        for (i in 0 until vertexCount) {
            val x = positions[i * 3]; val y = positions[i * 3 + 1]; val z = positions[i * 3 + 2]
            minX = min(minX, x); minY = min(minY, y); minZ = min(minZ, z)
            maxX = max(maxX, x); maxY = max(maxY, y); maxZ = max(maxZ, z)
        }
        return Vec3(minX.toDouble(), minY.toDouble(), minZ.toDouble()) to Vec3(maxX.toDouble(), maxY.toDouble(), maxZ.toDouble())
    }

    /** Returns a copy with every position moved by [d]. */
    fun translated(d: Vec3): MeshData {
        val p = positions.copyOf()
        for (i in 0 until vertexCount) {
            p[i * 3] += d.x.toFloat(); p[i * 3 + 1] += d.y.toFloat(); p[i * 3 + 2] += d.z.toFloat()
        }
        return MeshData(p, normals, indices)
    }

    companion object {
        val EMPTY = MeshData(FloatArray(0), FloatArray(0), IntArray(0))
    }
}

enum class Detail(val segments: Int, val rings: Int) { LOW(16, 8), MEDIUM(32, 16), HIGH(48, 24) }

/** Rotation used everywhere in the app: X first, then Y, then Z (R = Rz · Ry · Rx), degrees. */
object Rotation {
    fun matrix(deg: Vec3): DoubleArray {
        val (ax, ay, az) = Triple(Math.toRadians(deg.x), Math.toRadians(deg.y), Math.toRadians(deg.z))
        val cx = cos(ax); val sx = sin(ax); val cy = cos(ay); val sy = sin(ay); val cz = cos(az); val sz = sin(az)
        // Row-major 3x3
        return doubleArrayOf(
            cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx,
            sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx,
            -sy, cy * sx, cy * cx,
        )
    }

    fun apply(m: DoubleArray, v: Vec3) = Vec3(
        m[0] * v.x + m[1] * v.y + m[2] * v.z,
        m[3] * v.x + m[4] * v.y + m[5] * v.z,
        m[6] * v.x + m[7] * v.y + m[8] * v.z,
    )
}

object MeshFactory {

    /**
     * Mesh for a part, scaled to its size and rotated, centred on the part origin (not translated).
     * Add [Part.positionMm] to get subject coordinates.
     */
    fun forPart(part: Part, detail: Detail = Detail.MEDIUM): MeshData {
        val s = part.sizeMm
        val local = when (part.shape) {
            Shape.BOX, Shape.PLATE -> box()
            Shape.ROUNDED_BOX -> superEllipsoid(detail, 0.25)
            Shape.CYLINDER -> cylinder(detail)
            Shape.CONE -> cone(detail)
            Shape.SPHERE, Shape.ELLIPSOID -> sphere(detail)
            Shape.CAPSULE -> capsule(detail, capRatio = (min(s.x, s.z) / max(s.y, 1e-6)).coerceIn(0.0, 1.0))
            Shape.TORUS -> torus(detail, minorRatio = (s.y / max(min(s.x, s.z), 1e-6)).coerceIn(0.02, 0.98))
        }
        return transform(local, s, Rotation.matrix(part.rotationDeg))
    }

    /** Part mesh in subject coordinates (translated to the part's position). */
    fun forPartInSubject(part: Part, detail: Detail = Detail.MEDIUM): MeshData = forPart(part, detail).translated(part.positionMm)

    /**
     * The half of a part's subject-space mesh that lies behind the section plane z = 0,
     * returned in part-local coordinates. Used by the cutaway view; render it double-sided.
     */
    fun backHalf(part: Part, detail: Detail = Detail.MEDIUM): MeshData =
        clipZ(forPartInSubject(part, detail), keepBelow = 0.0).translated(part.positionMm * -1.0)

    // ── unit primitives (fit in a 1×1×1 box centred on the origin) ────────────────────────────

    private class Builder {
        val p = ArrayList<Float>(); val n = ArrayList<Float>(); val i = ArrayList<Int>()
        fun v(pos: Vec3, nor: Vec3): Int {
            p += pos.x.toFloat(); p += pos.y.toFloat(); p += pos.z.toFloat()
            val nn = nor.normalized()
            n += nn.x.toFloat(); n += nn.y.toFloat(); n += nn.z.toFloat()
            return p.size / 3 - 1
        }
        fun tri(a: Int, b: Int, c: Int) { i += a; i += b; i += c }
        fun quad(a: Int, b: Int, c: Int, d: Int) { tri(a, b, c); tri(a, c, d) }
        fun build() = MeshData(p.toFloatArray(), n.toFloatArray(), i.toIntArray())
    }

    fun box(): MeshData {
        val b = Builder()
        val h = 0.5
        val faces = listOf(
            Vec3(0.0, 0.0, 1.0) to listOf(Vec3(-h, -h, h), Vec3(h, -h, h), Vec3(h, h, h), Vec3(-h, h, h)),
            Vec3(0.0, 0.0, -1.0) to listOf(Vec3(h, -h, -h), Vec3(-h, -h, -h), Vec3(-h, h, -h), Vec3(h, h, -h)),
            Vec3(1.0, 0.0, 0.0) to listOf(Vec3(h, -h, h), Vec3(h, -h, -h), Vec3(h, h, -h), Vec3(h, h, h)),
            Vec3(-1.0, 0.0, 0.0) to listOf(Vec3(-h, -h, -h), Vec3(-h, -h, h), Vec3(-h, h, h), Vec3(-h, h, -h)),
            Vec3(0.0, 1.0, 0.0) to listOf(Vec3(-h, h, h), Vec3(h, h, h), Vec3(h, h, -h), Vec3(-h, h, -h)),
            Vec3(0.0, -1.0, 0.0) to listOf(Vec3(-h, -h, -h), Vec3(h, -h, -h), Vec3(h, -h, h), Vec3(-h, -h, h)),
        )
        for ((nor, q) in faces) {
            val idx = q.map { b.v(it, nor) }
            b.quad(idx[0], idx[1], idx[2], idx[3])
        }
        return b.build()
    }

    fun cylinder(d: Detail): MeshData {
        val b = Builder(); val seg = d.segments; val r = 0.5; val h = 0.5
        val ring0 = IntArray(seg + 1); val ring1 = IntArray(seg + 1)
        for (k in 0..seg) {
            val a = 2 * PI * k / seg
            val nor = Vec3(cos(a), 0.0, sin(a))
            ring0[k] = b.v(Vec3(r * cos(a), -h, r * sin(a)), nor)
            ring1[k] = b.v(Vec3(r * cos(a), h, r * sin(a)), nor)
        }
        for (k in 0 until seg) b.quad(ring0[k], ring1[k], ring1[k + 1], ring0[k + 1])
        cap(b, seg, r, h, up = true); cap(b, seg, r, -h, up = false)
        return b.build()
    }

    private fun cap(b: Builder, seg: Int, r: Double, y: Double, up: Boolean) {
        val nor = Vec3(0.0, if (up) 1.0 else -1.0, 0.0)
        val c = b.v(Vec3(0.0, y, 0.0), nor)
        val ring = IntArray(seg + 1) { k -> val a = 2 * PI * k / seg; b.v(Vec3(r * cos(a), y, r * sin(a)), nor) }
        for (k in 0 until seg) if (up) b.tri(c, ring[k + 1], ring[k]) else b.tri(c, ring[k], ring[k + 1])
    }

    fun cone(d: Detail): MeshData {
        val b = Builder(); val seg = d.segments; val r = 0.5; val h = 0.5
        val slope = r / (2 * h)
        for (k in 0 until seg) {
            val a0 = 2 * PI * k / seg; val a1 = 2 * PI * (k + 1) / seg; val am = (a0 + a1) / 2
            val n0 = Vec3(cos(a0), slope, sin(a0)); val n1 = Vec3(cos(a1), slope, sin(a1)); val nm = Vec3(cos(am), slope, sin(am))
            val p0 = b.v(Vec3(r * cos(a0), -h, r * sin(a0)), n0)
            val p1 = b.v(Vec3(r * cos(a1), -h, r * sin(a1)), n1)
            val tip = b.v(Vec3(0.0, h, 0.0), nm)
            b.tri(p0, tip, p1)
        }
        cap(b, seg, r, -h, up = false)
        return b.build()
    }

    fun sphere(d: Detail): MeshData {
        val b = Builder(); val seg = d.segments; val rings = d.rings
        val grid = Array(rings + 1) { IntArray(seg + 1) }
        for (j in 0..rings) {
            val phi = PI * j / rings
            for (k in 0..seg) {
                val th = 2 * PI * k / seg
                val nor = Vec3(sin(phi) * cos(th), cos(phi), sin(phi) * sin(th))
                grid[j][k] = b.v(nor * 0.5, nor)
            }
        }
        for (j in 0 until rings) for (k in 0 until seg) {
            val a = grid[j][k]; val c = grid[j + 1][k]; val e = grid[j + 1][k + 1]; val f = grid[j][k + 1]
            if (j != 0) b.tri(a, f, c)
            if (j != rings - 1) b.tri(f, e, c)
        }
        return b.build()
    }

    fun superEllipsoid(d: Detail, e: Double): MeshData {
        val b = Builder(); val seg = d.segments; val rings = d.rings
        fun sp(v: Double, p: Double) = sign(v) * abs(v).pow(p)
        val grid = Array(rings + 1) { IntArray(seg + 1) }
        for (j in 0..rings) {
            val phi = -PI / 2 + PI * j / rings
            for (k in 0..seg) {
                val th = -PI + 2 * PI * k / seg
                val x = sp(cos(phi), e) * sp(cos(th), e)
                val y = sp(sin(phi), e)
                val z = sp(cos(phi), e) * sp(sin(th), e)
                val nor = Vec3(sp(cos(phi), 2 - e) * sp(cos(th), 2 - e), sp(sin(phi), 2 - e), sp(cos(phi), 2 - e) * sp(sin(th), 2 - e))
                grid[j][k] = b.v(Vec3(x, y, z) * 0.5, if (nor.length() < 1e-9) Vec3(0.0, sign(y), 0.0) else nor)
            }
        }
        for (j in 0 until rings) for (k in 0 until seg) {
            val a = grid[j][k]; val c = grid[j + 1][k]; val e2 = grid[j + 1][k + 1]; val f = grid[j][k + 1]
            b.tri(a, c, f); b.tri(f, c, e2)
        }
        return b.build()
    }

    /** Capsule along Y in a unit box; [capRatio] = diameter / height. */
    fun capsule(d: Detail, capRatio: Double): MeshData {
        val b = Builder(); val seg = d.segments; val half = d.rings / 2
        val r = 0.5 * capRatio.coerceIn(0.05, 1.0)
        val body = 0.5 - r
        val rows = mutableListOf<IntArray>()
        // bottom hemisphere → top hemisphere, rings from south pole to north pole
        for (j in 0..half) {
            val phi = PI - (PI / 2) * j / half // PI .. PI/2
            rows += IntArray(seg + 1) { k ->
                val th = 2 * PI * k / seg
                val nor = Vec3(sin(phi) * cos(th), cos(phi), sin(phi) * sin(th))
                b.v(Vec3(nor.x * 0.5, -body + nor.y * r, nor.z * 0.5), Vec3(nor.x / 0.5, nor.y / r, nor.z / 0.5))
            }
        }
        for (j in 0..half) {
            val phi = (PI / 2) - (PI / 2) * j / half
            rows += IntArray(seg + 1) { k ->
                val th = 2 * PI * k / seg
                val nor = Vec3(sin(phi) * cos(th), cos(phi), sin(phi) * sin(th))
                b.v(Vec3(nor.x * 0.5, body + nor.y * r, nor.z * 0.5), Vec3(nor.x / 0.5, nor.y / r, nor.z / 0.5))
            }
        }
        for (j in 0 until rows.size - 1) for (k in 0 until seg) {
            val a = rows[j][k]; val c = rows[j + 1][k]; val e = rows[j + 1][k + 1]; val f = rows[j][k + 1]
            b.tri(a, c, f); b.tri(f, c, e)
        }
        return b.build()
    }

    /** Torus in the XZ plane; [minorRatio] = tube diameter / outer diameter. */
    fun torus(d: Detail, minorRatio: Double): MeshData {
        val b = Builder(); val seg = d.segments; val tubeSeg = max(8, d.rings)
        val rMinor = 0.5 * minorRatio
        val rMajor = 0.5 - rMinor
        val grid = Array(seg + 1) { IntArray(tubeSeg + 1) }
        for (k in 0..seg) {
            val u = 2 * PI * k / seg
            for (j in 0..tubeSeg) {
                val w = 2 * PI * j / tubeSeg
                val nor = Vec3(cos(w) * cos(u), sin(w), cos(w) * sin(u))
                val pos = Vec3((rMajor + rMinor * cos(w)) * cos(u), rMinor * sin(w), (rMajor + rMinor * cos(w)) * sin(u))
                grid[k][j] = b.v(pos, nor)
            }
        }
        for (k in 0 until seg) for (j in 0 until tubeSeg) {
            val a = grid[k][j]; val c = grid[k + 1][j]; val e = grid[k + 1][j + 1]; val f = grid[k][j + 1]
            b.tri(a, f, c); b.tri(f, e, c)
        }
        // The unit torus is 1 wide in XZ but only 2*rMinor tall; stretch Y so it fills a unit box.
        val p = b.build()
        val scaleY = if (rMinor > 0) 1.0 / (2 * rMinor) else 1.0
        return transform(p, Vec3(1.0, scaleY, 1.0), Rotation.matrix(Vec3.ZERO))
    }

    // ── transforms & clipping ─────────────────────────────────────────────────────────────────

    /** Scales a unit mesh to [size] and rotates by [rot] (row-major 3×3); normals use the inverse-transpose. */
    fun transform(m: MeshData, size: Vec3, rot: DoubleArray): MeshData {
        val pos = FloatArray(m.positions.size); val nor = FloatArray(m.normals.size)
        for (i in 0 until m.vertexCount) {
            val p = Rotation.apply(rot, Vec3(m.positions[i * 3] * size.x, m.positions[i * 3 + 1] * size.y, m.positions[i * 3 + 2] * size.z))
            val n0 = m.normal(i)
            val n = Rotation.apply(rot, Vec3(n0.x / size.x.nz(), n0.y / size.y.nz(), n0.z / size.z.nz())).normalized()
            pos[i * 3] = p.x.toFloat(); pos[i * 3 + 1] = p.y.toFloat(); pos[i * 3 + 2] = p.z.toFloat()
            nor[i * 3] = n.x.toFloat(); nor[i * 3 + 1] = n.y.toFloat(); nor[i * 3 + 2] = n.z.toFloat()
        }
        return MeshData(pos, nor, m.indices)
    }

    private fun Double.nz() = if (abs(this) < 1e-9) 1e-9 else this

    /** Keeps the part of the mesh with z ≤ [keepBelow], splitting triangles that cross the plane. */
    fun clipZ(m: MeshData, keepBelow: Double): MeshData {
        val b = Builder()
        fun lerp(a: Int, c: Int): Int {
            val pa = m.position(a); val pc = m.position(c)
            val t = ((keepBelow - pa.z) / (pc.z - pa.z)).coerceIn(0.0, 1.0)
            val na = m.normal(a); val nc = m.normal(c)
            return b.v(pa + (pc - pa) * t, na + (nc - na) * t)
        }
        val copied = HashMap<Int, Int>()
        fun keep(i: Int) = copied.getOrPut(i) { b.v(m.position(i), m.normal(i)) }
        for (t in 0 until m.triangleCount) {
            val ids = intArrayOf(m.indices[t * 3], m.indices[t * 3 + 1], m.indices[t * 3 + 2])
            val inside = ids.map { m.positions[it * 3 + 2] <= keepBelow + 1e-9 }
            when (inside.count { it }) {
                3 -> b.tri(keep(ids[0]), keep(ids[1]), keep(ids[2]))
                0 -> Unit
                1 -> {
                    val k = inside.indexOf(true)
                    val a = ids[k]; val bb = ids[(k + 1) % 3]; val c = ids[(k + 2) % 3]
                    b.tri(keep(a), lerp(a, bb), lerp(a, c))
                }
                2 -> {
                    val k = inside.indexOf(false)
                    val out = ids[k]; val a = ids[(k + 1) % 3]; val c = ids[(k + 2) % 3]
                    val ab = lerp(out, a); val cb = lerp(out, c)
                    // keep winding order (out, a, c) → quad (ab, a, c, cb)
                    b.tri(ab, keep(a), keep(c)); b.tri(ab, keep(c), cb)
                }
            }
        }
        return b.build()
    }
}

/** Wavefront OBJ of a whole teardown (with per-vertex colours, a widely supported extension). */
object ObjWriter {
    fun write(t: Teardown, explodeFactor: Double = 0.0, detail: Detail = Detail.MEDIUM): String = buildString {
        appendLine("# ${t.subject.name} — generated by Unbuilt (units: mm)")
        var base = 1
        for (part in t.parts) {
            val offset = part.explode * (t.envelope.maxMm * explodeFactor)
            val m = MeshFactory.forPartInSubject(part, detail).translated(offset)
            val (r, g, bl) = hexToRgb(part.color)
            appendLine("o ${part.id}")
            for (i in 0 until m.vertexCount) {
                val p = m.position(i)
                appendLine("v ${f(p.x)} ${f(p.y)} ${f(p.z)} ${f(r)} ${f(g)} ${f(bl)}")
            }
            for (i in 0 until m.vertexCount) {
                val n = m.normal(i)
                appendLine("vn ${f(n.x)} ${f(n.y)} ${f(n.z)}")
            }
            for (t2 in 0 until m.triangleCount) {
                val a = m.indices[t2 * 3] + base; val bb = m.indices[t2 * 3 + 1] + base; val c = m.indices[t2 * 3 + 2] + base
                appendLine("f $a//$a $bb//$bb $c//$c")
            }
            base += m.vertexCount
        }
    }

    private fun f(v: Double) = String.format(java.util.Locale.US, "%.4f", v)

    fun hexToRgb(hex: String): Triple<Double, Double, Double> {
        val c = hex.removePrefix("#").toLongOrNull(16) ?: 0x9AA4B2
        return Triple(((c shr 16) and 0xFF) / 255.0, ((c shr 8) and 0xFF) / 255.0, (c and 0xFF) / 255.0)
    }
}

@Suppress("unused")
private fun lengthOf(v: Vec3) = sqrt(v.dot(v))
