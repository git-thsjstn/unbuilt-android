package app.unbuilt.ui.three

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.SurfaceOrientation
import com.google.android.filament.VertexBuffer
import app.unbuilt.mesh.MeshData
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Filament buffers for one [MeshData] (positions in mm, lit with per-vertex tangent frames). */
class GpuMesh(val vertexBuffer: VertexBuffer, val indexBuffer: IndexBuffer, val box: Box) {
    fun destroy(engine: Engine) {
        engine.destroyVertexBuffer(vertexBuffer)
        engine.destroyIndexBuffer(indexBuffer)
    }

    companion object {
        fun build(engine: Engine, m: MeshData): GpuMesh {
            val n = m.vertexCount
            val positions = floats(m.positions)
            val normals = floats(m.normals)
            val quats = ByteBuffer.allocateDirect(n * 16).order(ByteOrder.nativeOrder()).asFloatBuffer()
            val orientation = SurfaceOrientation.Builder().vertexCount(n).normals(normals).build()
            orientation.getQuatsAsFloat(quats)
            orientation.destroy()
            quats.rewind()

            val vb = VertexBuffer.Builder()
                .vertexCount(n)
                .bufferCount(2)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
                .attribute(VertexBuffer.VertexAttribute.TANGENTS, 1, VertexBuffer.AttributeType.FLOAT4, 0, 16)
                .build(engine)
            vb.setBufferAt(engine, 0, positions)
            vb.setBufferAt(engine, 1, quats)

            val idx = ByteBuffer.allocateDirect(m.indices.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().put(m.indices).also { it.rewind() }
            val ib = IndexBuffer.Builder().indexCount(m.indices.size).bufferType(IndexBuffer.Builder.IndexType.UINT).build(engine)
            ib.setBuffer(engine, idx)

            val (lo, hi) = m.bounds()
            val box = Box(
                ((lo.x + hi.x) / 2).toFloat(), ((lo.y + hi.y) / 2).toFloat(), ((lo.z + hi.z) / 2).toFloat(),
                ((hi.x - lo.x) / 2).toFloat().coerceAtLeast(0.01f), ((hi.y - lo.y) / 2).toFloat().coerceAtLeast(0.01f), ((hi.z - lo.z) / 2).toFloat().coerceAtLeast(0.01f),
            )
            return GpuMesh(vb, ib, box)
        }

        private fun floats(a: FloatArray) = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(a).also { it.rewind() }
    }
}
