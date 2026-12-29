package app.unbuilt.ai

import app.unbuilt.model.Envelope
import app.unbuilt.model.MeasureSource
import app.unbuilt.model.Point2
import app.unbuilt.model.Samples
import app.unbuilt.model.TeardownJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PostProcessTest {
    private val base = Samples.watch.copy(
        parts = Samples.watch.parts.mapIndexed { i, p ->
            p.copy(anchor = if (i == 0) Point2(5000.0, 10.0) else Point2(100.0, 120.0), dimensionSource = MeasureSource.USER)
        },
    )

    @Test fun `image frame is pinned and out-of-frame anchors dropped`() {
        val (t, _) = Analyzer.postProcess(TeardownJson.encode(base), 800, 600, null)
        assertEquals(800, t.imageFrame.width); assertEquals(600, t.imageFrame.height)
        assertFalse(t.parts[0].anchor.isSet)
        assertTrue(t.parts[1].anchor.isSet)
        assertTrue("model can't claim measured dimensions", t.parts.all { it.dimensionSource == MeasureSource.AI_ESTIMATE })
        assertEquals(MeasureSource.AI_ESTIMATE, t.envelope.source)
    }

    @Test fun `a measured envelope wins and parts scale with it`() {
        val measured = Envelope(base.envelope.widthMm * 2, base.envelope.heightMm * 2, base.envelope.depthMm * 2, MeasureSource.AR_MEASURED, 4.0)
        val (t, _) = Analyzer.postProcess(TeardownJson.encode(base), 800, 600, measured)
        assertEquals(measured, t.envelope)
        assertEquals(base.parts[1].sizeMm.x * 2, t.parts[1].sizeMm.x, 1e-6)
    }

    @Test(expected = AiException::class)
    fun `unreadable output becomes a friendly error`() {
        Analyzer.postProcess("{\"subject\": ", 10, 10, null)
    }
}
