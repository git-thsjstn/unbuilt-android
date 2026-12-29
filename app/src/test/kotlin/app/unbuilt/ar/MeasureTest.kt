package app.unbuilt.ar

import app.unbuilt.model.MeasureSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class MeasureTest {
    @Test fun `box from three floor corners`() {
        // 300 mm along +X, 200 mm along -Z, on a table 0.75 m up.
        val b = Measure.box(P3(0f, 0.75f, 0f), P3(0.3f, 0.75f, 0f), P3(0.1f, 0.751f, -0.2f), 120.0)
        assertEquals(300.0, b.widthMm, 0.5)
        assertEquals(200.0, b.depthMm, 0.5)
        assertEquals(120.0, b.heightMm, 0.0)
        assertEquals(0f, b.yawRad, 1e-4f)
        assertEquals(0.15f, b.baseCenter.x, 1e-4f)
        assertEquals(-0.1f, b.baseCenter.z, 1e-4f)
    }

    @Test fun `box edges can run in any direction`() {
        // Width along +Z: yaw is -90°, depth goes toward +X.
        val b = Measure.box(P3(0f, 0f, 0f), P3(0f, 0f, 0.4f), P3(0.25f, 0f, 0.1f), 50.0)
        assertEquals(400.0, b.widthMm, 0.5)
        assertEquals(250.0, b.depthMm, 0.5)
        assertEquals((-PI / 2).toFloat(), b.yawRad, 1e-4f)
        assertEquals(0.125f, b.baseCenter.x, 1e-4f)
        assertEquals(0.2f, b.baseCenter.z, 1e-4f)
    }

    @Test fun `distance in millimetres`() {
        assertEquals(500.0, Measure.distanceMm(P3(0f, 0f, 0f), P3(0.3f, 0.4f, 0f)), 1e-3)
    }

    @Test fun `tolerance is honest for small objects`() {
        assertTrue(Measure.tolerancePct(1000.0, 800.0, 600.0) < 3.0)
        assertTrue(Measure.tolerancePct(40.0, 40.0, 10.0) >= 30.0 - 1e-9)
        val e = Measure.envelope(Measure.Box(300.0, 200.0, 100.0, 0f, P3(0f, 0f, 0f)))
        assertEquals(MeasureSource.AR_MEASURED, e.source)
        assertEquals(300.0, e.widthMm, 0.0); assertEquals(100.0, e.heightMm, 0.0); assertEquals(200.0, e.depthMm, 0.0)
    }

    @Test fun `height slider is logarithmic and round-trips`() {
        assertEquals(Measure.MIN_HEIGHT_MM, Measure.heightFromSlider(0f), 1e-6)
        assertEquals(Measure.MAX_HEIGHT_MM, Measure.heightFromSlider(1f), 1e-6)
        for (mm in listOf(8.0, 42.0, 300.0, 1500.0)) assertEquals(mm, Measure.heightFromSlider(Measure.sliderFromHeight(mm)), mm * 1e-4)
    }
}
