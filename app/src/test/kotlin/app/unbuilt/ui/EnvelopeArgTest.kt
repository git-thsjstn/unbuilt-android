package app.unbuilt.ui

import app.unbuilt.model.Envelope
import app.unbuilt.model.MeasureSource
import app.unbuilt.ui.nav.EnvelopeArg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EnvelopeArgTest {
    @Test fun `round trip`() {
        val e = Envelope(312.25, 98.5, 41.0, MeasureSource.AR_MEASURED, 3.4)
        assertEquals(e, EnvelopeArg.decode(EnvelopeArg.encode(e)))
    }

    @Test fun `rejects junk`() {
        assertNull(EnvelopeArg.decode(null))
        assertNull(EnvelopeArg.decode("1,2,3"))
        assertNull(EnvelopeArg.decode("0,2,3,USER,2"))
        assertNull(EnvelopeArg.decode("1,2,3,BOGUS,2"))
    }
}
