package app.unbuilt.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamProgressTest {
    @Test fun `stages advance as the JSON streams in`() {
        assertEquals(Stage.IDENTIFYING, StreamProgress.of("{\"schemaVersion\":1,").stage)

        val subject = "{\"schemaVersion\":1,\"subject\":{\"name\":\"Mechanical \\\"field\\\" watch\",\"category\":\"TECH\""
        val p1 = StreamProgress.of(subject)
        assertEquals(Stage.IDENTIFYING, p1.stage)
        assertEquals("Mechanical \"field\" watch", p1.subject)

        val parts = "$subject},\"parts\":[{\"id\":\"case\",\"name\":\"Case\"},{\"id\":\"crown\",\"name\":\"Crown\"},{\"id\":\"mo"
        val p2 = StreamProgress.of(parts)
        assertEquals(Stage.PARTS, p2.stage)
        assertEquals(3, p2.parts)

        val flows = "$parts\"}],\"flows\":[{\"from\":\"a\",\"to\":\"b\",\"kind\":\"torque\""
        assertEquals(Stage.FLOWS, StreamProgress.of(flows).stage)
        assertEquals(3, StreamProgress.of(flows).parts)

        assertEquals(Stage.FINISHING, StreamProgress.of("$flows}],\"howItWorks\":[\"The mainspring").stage)
    }

    @Test fun `no subject name before it is written`() {
        assertNull(StreamProgress.of("{\"subject\":{\"commonName\":\"x\"").subject)
    }
}
