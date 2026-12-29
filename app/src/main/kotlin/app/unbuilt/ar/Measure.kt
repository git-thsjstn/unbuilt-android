package app.unbuilt.ar

import app.unbuilt.model.Envelope
import app.unbuilt.model.MeasureSource
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sqrt

/** A point in ARCore world space, in metres (+Y up). */
data class P3(val x: Float, val y: Float, val z: Float) {
    operator fun minus(o: P3) = P3(x - o.x, y - o.y, z - o.z)
    fun length() = sqrt(x * x + y * y + z * z)
}

/**
 * Geometry for AR measuring. Kept free of ARCore types so it can be tested on
 * the JVM.
 */
object Measure {

    fun distanceMm(a: P3, b: P3): Double = (b - a).length() * 1000.0

    /**
     * A box measured from three base corners and a height: [a]→[b] runs along
     * the width; [c] is any point on the far side of the depth. Base points are
     * projected onto the horizontal plane through [a].
     */
    data class Box(val widthMm: Double, val depthMm: Double, val heightMm: Double, val yawRad: Float, val baseCenter: P3)

    fun box(a: P3, b: P3, c: P3, heightMm: Double): Box {
        val ux = b.x - a.x; val uz = b.z - a.z
        val w = hypot(ux.toDouble(), uz.toDouble())
        // Signed perpendicular distance of c from the line a→b on the floor plane.
        val cx = c.x - a.x; val cz = c.z - a.z
        val cross = if (w > 1e-6) (ux * cz - uz * cx) / w else 0.0
        val d = abs(cross)
        // Unit normal pointing from the a→b edge toward c.
        val nx = if (w > 1e-6) (-uz / w) * kotlin.math.sign(cross) else 0.0
        val nz = if (w > 1e-6) (ux / w) * kotlin.math.sign(cross) else 0.0
        val center = P3(
            (a.x + ux / 2 + nx * d / 2).toFloat(),
            a.y,
            (a.z + uz / 2 + nz * d / 2).toFloat(),
        )
        val yaw = atan2(-uz.toDouble(), ux.toDouble()).toFloat()
        return Box(w * 1000.0, d * 1000.0, heightMm, yaw, center)
    }

    /**
     * An honest tolerance for an AR measurement: about 2% relative error plus
     * ~4 mm absolute, expressed against the smallest side.
     */
    fun tolerancePct(w: Double, h: Double, d: Double): Double {
        val smallest = minOf(w, h, d).coerceAtLeast(1.0)
        return (2.0 + 4.0 / smallest * 100.0).coerceIn(2.0, 30.0)
    }

    fun envelope(b: Box): Envelope =
        Envelope(b.widthMm, b.heightMm, b.depthMm, MeasureSource.AR_MEASURED, tolerancePct(b.widthMm, b.heightMm, b.depthMm))

    /** Log-scale slider mapping so one control spans a coin to a car. */
    const val MIN_HEIGHT_MM = 5.0
    const val MAX_HEIGHT_MM = 3000.0

    fun heightFromSlider(t: Float): Double =
        exp(ln(MIN_HEIGHT_MM) + (ln(MAX_HEIGHT_MM) - ln(MIN_HEIGHT_MM)) * t.coerceIn(0f, 1f))

    fun sliderFromHeight(mm: Double): Float =
        ((ln(mm.coerceIn(MIN_HEIGHT_MM, MAX_HEIGHT_MM)) - ln(MIN_HEIGHT_MM)) / (ln(MAX_HEIGHT_MM) - ln(MIN_HEIGHT_MM))).toFloat()
}
