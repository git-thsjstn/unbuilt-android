package app.unbuilt.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object TeardownJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        encodeDefaults = true
        prettyPrint = false
    }

    val pretty: Json = Json(json) { prettyPrint = true }

    fun decode(text: String): Teardown = json.decodeFromString(Teardown.serializer(), text)
    fun encode(t: Teardown, pretty: Boolean = false): String =
        (if (pretty) this.pretty else json).encodeToString(Teardown.serializer(), t)
}

/**
 * JSON Schema handed to Claude's structured-output mode. Every object is closed
 * (`additionalProperties: false`) and every property is required, so the model's
 * output always decodes into [Teardown] without guessing.
 */
object TeardownSchema {

    private fun obj(vararg props: Pair<String, JsonElement>, description: String? = null): JsonObject =
        buildJsonObject {
            put("type", "object")
            description?.let { put("description", it) }
            put("properties", JsonObject(props.toMap()))
            put("required", JsonArray(props.map { JsonPrimitive(it.first) }))
            put("additionalProperties", false)
        }

    private fun str(description: String? = null) = buildJsonObject {
        put("type", "string"); description?.let { put("description", it) }
    }

    private fun num(description: String? = null) = buildJsonObject {
        put("type", "number"); description?.let { put("description", it) }
    }

    private fun int(description: String? = null) = buildJsonObject {
        put("type", "integer"); description?.let { put("description", it) }
    }

    private fun bool(description: String? = null) = buildJsonObject {
        put("type", "boolean"); description?.let { put("description", it) }
    }

    private fun arr(items: JsonElement, description: String? = null) = buildJsonObject {
        put("type", "array"); put("items", items); description?.let { put("description", it) }
    }

    private fun enumOf(values: List<String>, description: String? = null) = buildJsonObject {
        put("type", "string")
        put("enum", buildJsonArray { values.forEach { add(JsonPrimitive(it)) } })
        description?.let { put("description", it) }
    }

    private val vec3 = obj("x" to num(), "y" to num(), "z" to num())

    val schema: JsonObject by lazy {
        obj(
            "schemaVersion" to int("Always ${Teardown.SCHEMA_VERSION}."),
            "subject" to obj(
                "name" to str("Specific identification, e.g. 'Mechanical wristwatch (automatic)' or 'Western honey bee (worker)'."),
                "commonName" to str(),
                "category" to enumOf(Category.entries.map { it.name }),
                "summary" to str("Two or three sentences, plain language."),
                "confidence" to num("0..1 confidence in the identification."),
                "funFacts" to arr(str(), "2-4 surprising, accurate facts."),
            ),
            "classification" to obj(
                "system" to str("Linnaean taxonomy for organisms, otherwise a product/engineering taxonomy."),
                "ranks" to arr(obj("rank" to str(), "name" to str()), "Broadest rank first."),
            ),
            "envelope" to obj(
                "widthMm" to num(), "heightMm" to num(), "depthMm" to num(),
                "source" to enumOf(MeasureSource.entries.map { it.name }),
                "tolerancePct" to num("Expected +/- error in percent."),
            ),
            "parts" to arr(
                obj(
                    "id" to str("Short unique snake_case id."),
                    "name" to str(),
                    "parentId" to str("Id of the parent assembly, or empty string."),
                    "layer" to str("Layer or body system the part belongs to."),
                    "function" to str("What it does, one sentence."),
                    "material" to str(),
                    "shape" to enumOf(Shape.entries.map { it.name }, "Closest primitive. CYLINDER/CONE/CAPSULE run along local Y; TORUS lies in local XZ."),
                    "sizeMm" to vec3,
                    "positionMm" to vec3,
                    "rotationDeg" to vec3,
                    "explode" to vec3,
                    "explodeOrder" to int(),
                    "color" to str("#RRGGBB representative colour."),
                    "isShell" to bool("True for outer casings/skins peeled back in cutaway."),
                    "wallMm" to num("Wall thickness for shells, 0 for solids."),
                    "anchor" to obj("x" to num(), "y" to num()),
                    "specs" to arr(obj("key" to str(), "value" to str(), "unit" to str())),
                    "massG" to num("Estimated mass in grams, 0 if unknown."),
                    "confidence" to num("0..1"),
                    "dimensionSource" to enumOf(MeasureSource.entries.map { it.name }),
                ),
            ),
            "flows" to arr(obj("from" to str(), "to" to str(), "kind" to str(), "label" to str())),
            "howItWorks" to arr(str(), "3-7 ordered steps explaining the inner workings."),
            "notes" to arr(str()),
            "imageFrame" to obj("width" to int(), "height" to int()),
        )
    }

    fun schemaString(): String = schema.toString()
}
