package app.unbuilt.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ModelTest {
    @Test
    fun samplesRoundTripThroughJson() {
        for (s in Samples.all) {
            val text = TeardownJson.encode(s)
            assertEquals(s, TeardownJson.decode(text), s.subject.name)
        }
    }

    @Test
    fun samplesAreValidAndFitTheirEnvelope() {
        for (s in Samples.all) {
            val r = TeardownValidator.clean(s)
            val ids = r.teardown.parts.map { it.id }
            assertEquals(ids.size, ids.toSet().size, "unique ids in ${s.subject.name}")
            assertTrue(r.teardown.flows.size == s.flows.size, "flows reference real parts in ${s.subject.name}: ${r.warnings}")
            val e = s.envelope
            for (p in s.parts) {
                val slack = 1 + e.tolerancePct / 100
                assertTrue(kotlin.math.abs(p.positionMm.x) <= e.widthMm / 2 * slack, "${p.id} x inside")
                assertTrue(kotlin.math.abs(p.positionMm.y) <= e.heightMm / 2 * slack, "${p.id} y inside")
                assertTrue(kotlin.math.abs(p.positionMm.z) <= e.depthMm / 2 * slack, "${p.id} z inside")
            }
        }
    }

    @Test
    fun validatorRepairsBadOutput() {
        val bad = Samples.watch.copy(
            parts = Samples.watch.parts.take(3).map { it.copy(id = "dup", color = "red", sizeMm = Vec3(-1.0, 0.0, Double.NaN)) } +
                Samples.watch.parts[3].copy(parentId = "missing"),
        )
        val r = TeardownValidator.clean(bad)
        assertEquals(4, r.teardown.parts.map { it.id }.toSet().size)
        assertTrue(r.teardown.parts.all { it.sizeMm.x > 0 && it.sizeMm.y > 0 && it.sizeMm.z > 0 })
        assertTrue(r.teardown.parts.all { it.color.matches(Regex("#[0-9A-F]{6}")) })
        assertEquals("", r.teardown.parts[3].parentId)
        assertTrue(r.warnings.isNotEmpty())
    }

    @Test
    fun schemaIsClosedAndFullyRequired() {
        fun check(el: JsonElement, path: String) {
            if (el !is JsonObject) return
            if ((el["type"] as? JsonPrimitive)?.content == "object") {
                val props = el["properties"]!!.jsonObject
                val req = el["required"]!!.jsonArray.map { (it as JsonPrimitive).content }.toSet()
                assertEquals(props.keys, req, "all properties required at $path")
                assertEquals("false", el["additionalProperties"].toString(), "closed object at $path")
                props.forEach { (k, v) -> check(v, "$path.$k") }
            }
            el["items"]?.let { check(it, "$path[]") }
        }
        check(TeardownSchema.schema, "$")
        // Every Teardown field is described by the schema.
        val keys = TeardownSchema.schema["properties"]!!.jsonObject.keys
        val encoded = kotlinx.serialization.json.Json.parseToJsonElement(TeardownJson.encode(Samples.watch)).jsonObject.keys
        assertEquals(encoded, keys)
        val partKeys = (TeardownSchema.schema["properties"]!!.jsonObject["parts"]!!.jsonObject["items"]!!.jsonObject["properties"]!!.jsonObject).keys
        val encodedPart = (kotlinx.serialization.json.Json.parseToJsonElement(TeardownJson.encode(Samples.watch)).jsonObject["parts"] as JsonArray)[0].jsonObject.keys
        assertEquals(encodedPart, partKeys)
    }

    @Test
    fun unitsAvoidFalsePrecision() {
        assertEquals("41 mm", Units.length(41.37, tolerancePct = 15.0))
        assertEquals("41.4 mm", Units.length(41.37, tolerancePct = 5.0))
        assertEquals("1.63 in", Units.length(41.37, LengthUnit.INCH, tolerancePct = 5.0))
        assertEquals("1200", Units.length(1234.0, withUnit = false, tolerancePct = 15.0))
        assertEquals("1:20", DrawingScales.all.first { it.second <= 0.0948 }.first)
        assertEquals("5:1", DrawingScales.all.first { it.second <= 7.6 }.first)
    }

    @Test
    fun rescaleToMeasuredEnvelope() {
        val m = Envelope(88.0, 94.0, 24.0, MeasureSource.AR_MEASURED, 3.0)
        val r = TeardownValidator.rescaleTo(Samples.watch, m)
        assertEquals(m, r.envelope)
        assertEquals(Samples.watch.parts[0].sizeMm.x * 2, r.parts[0].sizeMm.x, 1e-9)
    }
}
