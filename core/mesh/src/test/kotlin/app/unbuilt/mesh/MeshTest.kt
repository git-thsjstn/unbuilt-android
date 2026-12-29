package app.unbuilt.mesh

import app.unbuilt.model.Part
import app.unbuilt.model.Samples
import app.unbuilt.model.Shape
import app.unbuilt.model.Vec3
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

class MeshTest {
    private fun valid(m: MeshData, label: String) {
        assertTrue(m.triangleCount > 0, "$label has triangles")
        assertTrue(m.indices.all { it in 0 until m.vertexCount }, "$label indices in range")
        for (i in 0 until m.vertexCount) assertTrue(abs(m.normal(i).length() - 1) < 1e-3, "$label normal $i unit")
    }

    @Test
    fun everyShapeBuildsAValidMeshOfTheRightSize() {
        for (shape in Shape.entries) {
            val size = Vec3(40.0, 20.0, 10.0)
            val part = Part(id = "p", name = "p", layer = "l", shape = shape, sizeMm = size)
            val m = MeshFactory.forPart(part)
            valid(m, shape.name)
            val (lo, hi) = m.bounds()
            val ext = hi - lo
            assertTrue(abs(ext.x - size.x) < 0.5 && abs(ext.y - size.y) < 0.5 && abs(ext.z - size.z) < 0.5, "$shape extent $ext")
        }
    }

    @Test
    fun windingFacesOutwardForConvexShapes() {
        for (shape in listOf(Shape.BOX, Shape.CYLINDER, Shape.SPHERE, Shape.CONE, Shape.CAPSULE, Shape.ROUNDED_BOX)) {
            val m = MeshFactory.forPart(Part(id = "p", name = "p", layer = "l", shape = shape, sizeMm = Vec3(10.0, 10.0, 10.0)))
            var outward = 0
            for (t in 0 until m.triangleCount) {
                val a = m.position(m.indices[t * 3]); val b = m.position(m.indices[t * 3 + 1]); val c = m.position(m.indices[t * 3 + 2])
                val e1 = b - a; val e2 = c - a
                val n = Vec3(e1.y * e2.z - e1.z * e2.y, e1.z * e2.x - e1.x * e2.z, e1.x * e2.y - e1.y * e2.x)
                val centroid = (a + b + c) * (1.0 / 3)
                if (n.dot(centroid) >= -1e-9) outward++
            }
            assertTrue(outward >= m.triangleCount * 0.98, "$shape: $outward of ${m.triangleCount} outward")
        }
    }

    @Test
    fun rotationMapsLocalYToZForCylinderFacingViewer() {
        val v = Rotation.apply(Rotation.matrix(Vec3(90.0, 0.0, 0.0)), Vec3(0.0, 1.0, 0.0))
        assertTrue(abs(v.z - 1) < 1e-9 && abs(v.y) < 1e-9)
    }

    @Test
    fun backHalfKeepsOnlyGeometryBehindTheSectionPlane() {
        for (s in Samples.all) for (p in s.parts.filter { it.isShell }) {
            val half = MeshFactory.backHalf(p).translated(p.positionMm)
            valid(half, p.id)
            for (i in 0 until half.vertexCount) assertTrue(half.position(i).z <= 1e-4, "${p.id} z ${half.position(i).z}")
        }
    }

    @Test
    fun objExportContainsEveryPart() {
        val obj = ObjWriter.write(Samples.scooter, 0.5)
        for (p in Samples.scooter.parts) assertTrue(obj.contains("o ${p.id}\n"))
        assertTrue(obj.lines().count { it.startsWith("f ") } > 100)
    }
}
