package app.unbuilt.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

enum class LengthUnit(val symbol: String, val mmPer: Double) {
    MM("mm", 1.0),
    INCH("in", 25.4);
}

object Units {
    /**
     * Formats a length with precision that matches its magnitude and tolerance,
     * so we never print false precision (e.g. "41.37 mm ±15 %").
     */
    fun length(mm: Double, unit: LengthUnit = LengthUnit.MM, withUnit: Boolean = true, tolerancePct: Double? = null): String {
        val v = mm / unit.mmPer
        val text = round(v, significant = significantDigits(tolerancePct))
        return if (withUnit) "$text ${unit.symbol}" else text
    }

    fun size(v: Vec3, unit: LengthUnit = LengthUnit.MM, tolerancePct: Double? = null): String =
        listOf(v.x, v.y, v.z).joinToString(" × ") { length(it, unit, withUnit = false, tolerancePct = tolerancePct) } + " ${unit.symbol}"

    fun mass(g: Double): String = when {
        g <= 0 -> "—"
        g < 1 -> "${round(g * 1000, 2)} mg"
        g < 1000 -> "${round(g, 3)} g"
        else -> "${round(g / 1000, 3)} kg"
    }

    fun percent(v: Double): String = "${(v * 100).roundToLong()} %"

    private fun significantDigits(tolerancePct: Double?): Int = when {
        tolerancePct == null -> 3
        tolerancePct <= 1 -> 4
        tolerancePct <= 10 -> 3
        else -> 2
    }

    /** Rounds to [significant] significant figures but never more than 2 decimals; trims trailing zeros. */
    fun round(v: Double, significant: Int): String {
        if (v == 0.0 || !v.isFinite()) return "0"
        val mag = kotlin.math.floor(log10(abs(v))).toInt()
        val decimals = (significant - 1 - mag).coerceIn(0, 2)
        val factor = 10.0.pow(significant - 1 - mag)
        val rounded = (v * factor).roundToLong() / factor
        val s = String.format(Locale.US, "%.${decimals}f", rounded)
        return if (s.contains('.')) s.trimEnd('0').trimEnd('.') else s
    }
}

/** Standard drawing scales (ISO 5455). Returned as paper/real ratio. */
object DrawingScales {
    private val reductions = listOf(1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000)
    private val enlargements = listOf(50, 20, 10, 5, 2)

    val all: List<Pair<String, Double>> =
        enlargements.map { "$it:1" to it.toDouble() } + reductions.map { "1:$it" to 1.0 / it }

    /** Largest standard scale at which [realMm] fits into [paperMm]. */
    fun fit(realMm: Double, paperMm: Double): Pair<String, Double> =
        all.firstOrNull { realMm * it.second <= paperMm } ?: all.last()
}
