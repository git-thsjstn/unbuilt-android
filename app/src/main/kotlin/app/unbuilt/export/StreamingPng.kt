package app.unbuilt.export

import java.io.DataOutputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Minimal streaming PNG encoder (8-bit RGB). Rows are compressed as they arrive, so very large
 * images (e.g. 8K print exports) can be rendered in strips without holding the whole bitmap.
 */
class StreamingPng(out: OutputStream, private val width: Int, private val height: Int, dpi: Int = 300) : AutoCloseable {
    private val data = DataOutputStream(out)
    private val deflater = Deflater(6)
    private val buf = ByteArray(64 * 1024)
    private val row = ByteArray(1 + width * 3)
    private var rowsWritten = 0

    init {
        require(width > 0 && height > 0)
        data.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A))
        chunk("IHDR") { d ->
            d.writeInt(width); d.writeInt(height)
            d.writeByte(8) // bit depth
            d.writeByte(2) // colour type: truecolour RGB
            d.writeByte(0); d.writeByte(0); d.writeByte(0) // deflate, adaptive filter, no interlace
        }
        val ppm = (dpi / 0.0254).toInt()
        chunk("pHYs") { d -> d.writeInt(ppm); d.writeInt(ppm); d.writeByte(1) }
    }

    /** Appends rows from ARGB pixels ([pixels] holds [rows] rows of [width]). */
    fun writeRows(pixels: IntArray, rows: Int) {
        for (r in 0 until rows) {
            if (rowsWritten >= height) return
            row[0] = 0 // filter: none
            var o = 1
            val base = r * width
            for (x in 0 until width) {
                val p = pixels[base + x]
                row[o++] = (p shr 16).toByte(); row[o++] = (p shr 8).toByte(); row[o++] = p.toByte()
            }
            deflater.setInput(row)
            drain(false)
            rowsWritten++
        }
    }

    private fun drain(finish: Boolean) {
        if (finish) deflater.finish()
        while (true) {
            val n = deflater.deflate(buf, 0, buf.size)
            if (n > 0) chunkRaw("IDAT", buf, n)
            if (finish) { if (deflater.finished()) break } else if (deflater.needsInput()) break
        }
    }

    override fun close() {
        require(rowsWritten == height) { "Wrote $rowsWritten of $height rows" }
        drain(true)
        deflater.end()
        chunkRaw("IEND", ByteArray(0), 0)
        data.flush()
    }

    private fun chunk(type: String, body: (DataOutputStream) -> Unit) {
        val bytes = java.io.ByteArrayOutputStream()
        DataOutputStream(bytes).use(body)
        val b = bytes.toByteArray()
        chunkRaw(type, b, b.size)
    }

    private fun chunkRaw(type: String, body: ByteArray, len: Int) {
        val t = type.toByteArray(Charsets.US_ASCII)
        data.writeInt(len)
        data.write(t)
        data.write(body, 0, len)
        val crc = CRC32()
        crc.update(t)
        crc.update(body, 0, len)
        data.writeInt(crc.value.toInt())
    }
}
