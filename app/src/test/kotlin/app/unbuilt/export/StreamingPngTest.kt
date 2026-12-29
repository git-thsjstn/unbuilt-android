package app.unbuilt.export

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

class StreamingPngTest {
    @Test fun `strips decode to the right pixels`() {
        val w = 37; val h = 23
        val out = ByteArrayOutputStream()
        StreamingPng(out, w, h, dpi = 300).use { png ->
            var y = 0
            while (y < h) {
                val rows = minOf(8, h - y)
                val px = IntArray(w * rows) { i -> val yy = y + i / w; val x = i % w; (0xFF shl 24) or ((x * 7 and 0xFF) shl 16) or ((yy * 11 and 0xFF) shl 8) or 0x40 }
                png.writeRows(px, rows)
                y += rows
            }
        }
        val img = ImageIO.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals(w, img.width); assertEquals(h, img.height)
        for ((x, y) in listOf(0 to 0, 36 to 22, 10 to 5, 20 to 17)) {
            assertEquals(((x * 7 and 0xFF) shl 16) or ((y * 11 and 0xFF) shl 8) or 0x40, img.getRGB(x, y) and 0xFFFFFF)
        }
    }
}
