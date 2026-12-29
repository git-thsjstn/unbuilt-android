package app.unbuilt.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import app.unbuilt.drawing.ProjectedPart
import app.unbuilt.drawing.Pt
import app.unbuilt.drawing.Rect
import app.unbuilt.drawing.View
import app.unbuilt.mesh.Detail
import app.unbuilt.model.Teardown
import kotlin.math.min

/**
 * A shaded exploded isometric of a teardown, drawn straight from the spec. Used for cards and
 * placeholders when there's no photo. Paths are built once per size.
 */
@Composable
fun TeardownThumbnail(
    teardown: Teardown,
    modifier: Modifier = Modifier,
    explode: Double = 0.45,
    outline: Color = Color.Black.copy(alpha = 0.55f),
    light: Color = Color.White,
) {
    val parts = remember(teardown, explode) {
        ProjectedPart.of(teardown, View.ISO, explode, Detail.LOW).sortedBy { it.centerDepth }.map { pp ->
            Triple(pp.part.color, pp.outline, pp.shadedTriangles())
        }
    }
    Canvas(
        modifier.drawWithCache {
            val all = parts.flatMap { it.second }
            if (all.isEmpty()) return@drawWithCache onDrawBehind { }
            val b = Rect.of(all)
            val s = min(size.width / b.width.coerceAtLeast(1e-6), size.height / b.height.coerceAtLeast(1e-6)).toFloat() * 0.86f
            val ox = size.width / 2 - ((b.left + b.right) / 2).toFloat() * s
            val oy = size.height / 2 + ((b.top + b.bottom) / 2).toFloat() * s
            fun map(p: Pt) = Offset(ox + p.x.toFloat() * s, oy - p.y.toFloat() * s)
            fun pathOf(poly: List<Pt>) = Path().apply {
                poly.forEachIndexed { i, p -> val o = map(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
                close()
            }
            // Per part: shading bucketed into a few tones (one path each), then the outline.
            val layers = parts.map { (hex, hull, tris) ->
                val base = hexColor(hex)
                val buckets = HashMap<Int, Path>()
                for ((tri, shade, _) in tris) {
                    val k = (shade.coerceIn(0.0, 1.3) * 8).toInt()
                    val path = buckets.getOrPut(k) { Path() }
                    tri.forEachIndexed { i, p -> val o = map(p); if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
                    path.close()
                }
                Triple(buckets.map { (k, p) -> p to shadeColor(base, k / 8f, light) }, pathOf(hull), base)
            }
            val stroke = Stroke(width = (1.1f * density).coerceAtLeast(1f))
            onDrawBehind {
                for ((fills, hull, base) in layers) {
                    drawPath(hull, base)
                    for ((p, c) in fills) {
                        drawPath(p, c)
                        drawPath(p, c, style = Stroke(0.6f))
                    }
                    drawPath(hull, outline, style = stroke)
                }
            }
        },
    ) {}
}

private fun shadeColor(base: Color, shade: Float, light: Color): Color =
    if (shade <= 1f) lerp(Color.Black, base, (0.35f + 0.65f * shade).coerceIn(0f, 1f))
    else lerp(base, light, ((shade - 1f) * 1.2f).coerceIn(0f, 0.5f))
