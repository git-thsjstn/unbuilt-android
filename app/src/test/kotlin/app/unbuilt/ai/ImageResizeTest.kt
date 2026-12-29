package app.unbuilt.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageResizeTest {

    private fun check(w: Int, h: Int) {
        val (nw, nh) = ImageResize.fit(w, h)
        assertTrue("long edge ${maxOf(nw, nh)} for $w×$h", maxOf(nw, nh) <= ImageResize.MAX_EDGE)
        assertTrue("patches ${ImageResize.patches(nw, nh)} for $w×$h", ImageResize.patches(nw, nh) <= ImageResize.MAX_PATCHES)
        assertTrue("never upscales", nw <= w && nh <= h)
        // Aspect ratio is kept to within a pixel of rounding.
        assertEquals(w.toDouble() / h, nw.toDouble() / nh, 2.0 / minOf(nw, nh))
    }

    @Test fun `phone photos fit both limits`() {
        check(4032, 3024)   // 12 MP 4:3
        check(3024, 4032)   // portrait
        check(8000, 6000)   // 48 MP
        check(4000, 1800)   // panorama-ish
        check(1080, 7000)   // tall screenshot
    }

    @Test fun `small images are left alone`() {
        assertEquals(800 to 600, ImageResize.fit(800, 600))
        assertEquals(1 to 1, ImageResize.fit(1, 1))
    }

    @Test fun `the edge limit binds for wide images and the token limit for square ones`() {
        val (w, h) = ImageResize.fit(6000, 1000)
        assertEquals(2576, w); assertTrue(h in 428..430)
        val (sw, sh) = ImageResize.fit(5000, 5000)
        assertTrue(sw == sh && ImageResize.patches(sw, sh) <= 4784 && sw > 1900)
    }

    @Test fun `92 by 52 patches is exactly the budget`() {
        assertEquals(4784, ImageResize.patches(2576, 1456))
        assertEquals(2576 to 1456, ImageResize.fit(2576, 1456))
    }
}
