package app.unbuilt.model

import kotlinx.serialization.Serializable

/**
 * The single source of truth for one analysed subject.
 *
 * Every view (photo overlay, 2D drawing sheets, exploded 3D, AR) and every export
 * (SVG, DXF, PDF, PNG, OBJ) is derived from this structure, so they always agree.
 *
 * Coordinate convention (all lengths in millimetres):
 *  - origin at the centre of the subject's bounding envelope
 *  - +X to the right, +Y up, +Z toward the viewer (out of the photo)
 *  - a part's [Part.sizeMm] is its local bounding size before rotation;
 *    cylinders, cones and capsules run along their local Y axis, tori lie in the local XZ plane.
 */
@Serializable
data class Teardown(
    val schemaVersion: Int = SCHEMA_VERSION,
    val subject: Subject,
    val classification: Classification,
    val envelope: Envelope,
    val parts: List<Part>,
    val flows: List<Flow> = emptyList(),
    val howItWorks: List<String> = emptyList(),
    val notes: List<String> = emptyList(),
    /** Pixel size of the image the analysis looked at; [Part.anchor] values are in this frame. */
    val imageFrame: ImageFrame = ImageFrame(),
) {
    fun part(id: String): Part? = parts.firstOrNull { it.id == id }

    /** Distinct layer / system names in first-seen order. */
    val layers: List<String> get() = parts.map { it.layer }.distinct()

    companion object {
        const val SCHEMA_VERSION = 1
    }
}

@Serializable
enum class Category { TECH, ANIMAL, PLANT, VEHICLE, OBJECT }

@Serializable
data class Subject(
    val name: String,
    val commonName: String = "",
    val category: Category,
    val summary: String,
    /** 0..1 confidence in the identification. */
    val confidence: Double = 0.5,
    val funFacts: List<String> = emptyList(),
)

@Serializable
data class Classification(
    /** e.g. "Linnaean taxonomy" or "Product taxonomy (UNSPSC-style)". */
    val system: String,
    val ranks: List<Rank>,
)

@Serializable
data class Rank(val rank: String, val name: String)

@Serializable
enum class MeasureSource { AI_ESTIMATE, AR_MEASURED, USER }

@Serializable
data class Envelope(
    val widthMm: Double,
    val heightMm: Double,
    val depthMm: Double,
    val source: MeasureSource = MeasureSource.AI_ESTIMATE,
    /** Expected +/- error as a percentage of each dimension. */
    val tolerancePct: Double = 15.0,
) {
    val maxMm: Double get() = maxOf(widthMm, heightMm, depthMm)
    val size: Vec3 get() = Vec3(widthMm, heightMm, depthMm)
}

@Serializable
enum class Shape { BOX, ROUNDED_BOX, CYLINDER, CAPSULE, CONE, SPHERE, ELLIPSOID, TORUS, PLATE }

@Serializable
data class Vec3(val x: Double = 0.0, val y: Double = 0.0, val z: Double = 0.0) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Double) = Vec3(x * s, y * s, z * s)
    fun length(): Double = kotlin.math.sqrt(x * x + y * y + z * z)
    fun normalized(): Vec3 = length().let { if (it < 1e-9) ZERO else Vec3(x / it, y / it, z / it) }
    fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z

    companion object {
        val ZERO = Vec3()
    }
}

@Serializable
data class Point2(val x: Double = -1.0, val y: Double = -1.0) {
    val isSet: Boolean get() = x >= 0 && y >= 0
}

@Serializable
data class ImageFrame(val width: Int = 0, val height: Int = 0)

@Serializable
data class Spec(val key: String, val value: String, val unit: String = "")

@Serializable
data class Part(
    val id: String,
    val name: String,
    /** Id of the assembly this part belongs to, or "" for top level. */
    val parentId: String = "",
    /** Layer or body system, e.g. "Housing", "Power", "Skeletal", "Vascular tissue". */
    val layer: String,
    val function: String = "",
    val material: String = "",
    val shape: Shape = Shape.BOX,
    val sizeMm: Vec3,
    val positionMm: Vec3 = Vec3.ZERO,
    val rotationDeg: Vec3 = Vec3.ZERO,
    /** Exploded-view offset as a fraction of the envelope's largest dimension. */
    val explode: Vec3 = Vec3.ZERO,
    val explodeOrder: Int = 0,
    /** #RRGGBB */
    val color: String = "#9AA4B2",
    /** True for outer casings / skins that the cutaway view peels back. */
    val isShell: Boolean = false,
    /** Wall thickness for shells in mm (0 = solid). */
    val wallMm: Double = 0.0,
    /** Where the part is visible in the analysed image, in [Teardown.imageFrame] pixels; (-1,-1) if hidden. */
    val anchor: Point2 = Point2(),
    val specs: List<Spec> = emptyList(),
    val massG: Double = 0.0,
    val confidence: Double = 0.5,
    val dimensionSource: MeasureSource = MeasureSource.AI_ESTIMATE,
) {
    val isRoot: Boolean get() = parentId.isEmpty()
}

@Serializable
data class Flow(
    val from: String,
    val to: String,
    /** power, data, signal, fluid, air, fuel, force, torque, heat, light, blood, nerve, nutrient, water, sugar … */
    val kind: String,
    val label: String = "",
)
