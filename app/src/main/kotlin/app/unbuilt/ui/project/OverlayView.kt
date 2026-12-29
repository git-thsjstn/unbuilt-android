package app.unbuilt.ui.project

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.unbuilt.drawing.Callouts
import app.unbuilt.drawing.DrawingStyle
import app.unbuilt.drawing.Pt
import app.unbuilt.drawing.Rect
import app.unbuilt.drawing.Sheet
import app.unbuilt.drawing.SheetComposer
import app.unbuilt.drawing.SheetKind
import app.unbuilt.model.LengthUnit
import app.unbuilt.model.Teardown
import app.unbuilt.model.Units
import app.unbuilt.render.SheetRenderer
import app.unbuilt.ui.components.hexColor
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics
import app.unbuilt.ui.theme.DataText
import app.unbuilt.ui.theme.LocalReduceMotion
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The photo with live technical labels. Anchors come from the AI's pixel coordinates; without a
 * photo (samples, remixes) a shaded front render stands in and anchors are part centroids.
 */
@Composable
fun OverlayView(
    teardown: Teardown,
    photo: Bitmap?,
    itemNumbers: Map<String, Int>,
    unit: LengthUnit,
    selected: String?,
    showLabels: Boolean,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = haptics()
    val reduce = LocalReduceMotion.current
    val reveal = remember(teardown, photo) { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(teardown, photo) { if (!reduce) reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }

    // Synthetic front render (mm space, 200 mm wide) for projects without a photo.
    val render = remember(teardown, photo == null) {
        if (photo != null) null else {
            val area = Rect(0.0, 0.0, 200.0, 200.0)
            val (items, anchors) = SheetComposer(teardown).frontRender(area)
            Sheet("front", SheetKind.OVERLAY, 200.0, 200.0, items) to anchors
        }
    }
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current

    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest)) {
        val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
        val labelW = with(density) { 128.dp.toPx() }
        val edge = with(density) { 8.dp.toPx() }

        // Where the picture sits on screen.
        val contentAspect = if (photo != null) photo.width.toFloat() / photo.height else 1f
        val inset = if (showLabels) labelW * 0.55f else 0f
        val availW = wPx - inset * 2
        val cw = min(availW, hPx * contentAspect); val ch = cw / contentAspect
        val cx0 = (wPx - cw) / 2; val cy0 = (hPx - ch) / 2

        val anchors: Map<String, Offset> = remember(teardown, photo, wPx, hPx, showLabels) {
            if (photo != null) {
                val fw = teardown.imageFrame.width.takeIf { it > 0 }?.toFloat() ?: photo.width.toFloat()
                val fh = teardown.imageFrame.height.takeIf { it > 0 }?.toFloat() ?: photo.height.toFloat()
                teardown.parts.filter { it.anchor.isSet }.associate { p ->
                    p.id to Offset(cx0 + p.anchor.x.toFloat() / fw * cw, cy0 + p.anchor.y.toFloat() / fh * ch)
                }
            } else {
                render?.second?.mapValues { (_, pt) -> Offset(cx0 + (pt.x / 200.0).toFloat() * cw, cy0 + (pt.y / 200.0).toFloat() * ch) } ?: emptyMap()
            }
        }
        val placed = remember(anchors, wPx, hPx) {
            Callouts.layout(
                anchors.map { Callouts.Request(it.key, Pt(it.value.x.toDouble(), it.value.y.toDouble())) },
                leftX = edge.toDouble(), rightX = (wPx - edge).toDouble(),
                // Clear the labels toggle that sits in the top corner.
                top = with(density) { 76.dp.toPx() }.toDouble(), bottom = (hPx - with(density) { 28.dp.toPx() }).toDouble(),
                centerX = (wPx / 2).toDouble(), maxSpacing = with(density) { 44.dp.toPx() }.toDouble(),
            )
        }

        if (photo != null) {
            val img = remember(photo) { photo.asImageBitmap() }
            Image(
                img, "Photo of ${teardown.subject.name}",
                Modifier.offset { IntOffset(cx0.roundToInt(), cy0.roundToInt()) }.size(with(density) { cw.toDp() }, with(density) { ch.toDp() }).clip(RoundedCornerShape(16.dp)),
                contentScale = ContentScale.Fit,
            )
        } else if (render != null) {
            val renderer = remember { SheetRenderer(DrawingStyle.TECHNICAL) }
            Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas { c ->
                    val nc = c.nativeCanvas
                    nc.save(); nc.translate(cx0, cy0); nc.scale(cw / 200f, ch / 200f)
                    renderer.draw(nc, render.first, highlight = selected, drawPaper = false)
                    nc.restore()
                }
            }
        }

        if (showLabels) {
            val p = reveal.value
            Canvas(Modifier.fillMaxSize()) {
                for (pl in placed) {
                    val on = pl.id == selected
                    val col = if (on) primary else onSurface.copy(alpha = 0.85f)
                    val a = Offset(pl.anchor.x.toFloat(), pl.anchor.y.toFloat())
                    val end = Offset(if (pl.left) pl.label.x.toFloat() + labelW else pl.label.x.toFloat() - labelW, pl.label.y.toFloat())
                    // Leaders grow out from the part as they appear.
                    val e = a + (end - a) * p
                    drawLine(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.35f), a, e, strokeWidth = 4.dp.toPx())
                    drawLine(col, a, e, strokeWidth = (if (on) 2.2f else 1.3f).dp.toPx())
                    drawCircle(androidx.compose.ui.graphics.Color.White, 5.dp.toPx() * p, a)
                    drawCircle(col, 3.5.dp.toPx() * p, a)
                    if (on) drawCircle(primary.copy(alpha = 0.35f), 12.dp.toPx(), a, style = Stroke(2.dp.toPx()))
                }
            }
            for (pl in placed) {
                val part = teardown.part(pl.id) ?: continue
                val on = pl.id == selected
                val x = if (pl.left) pl.label.x.toFloat() else pl.label.x.toFloat() - labelW
                val y = pl.label.y.toFloat() - with(density) { 18.dp.toPx() }
                Row(
                    Modifier
                        .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                        .widthIn(max = with(density) { labelW.toDp() })
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                        .border(1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                        .semantics { contentDescription = "${part.name}, ${Units.size(part.sizeMm, unit, teardown.envelope.tolerancePct)}"; this.selected = on }
                        .clickable(role = Role.Button) { haptic(Haptic.TAP); onSelect(pl.id) }
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(hexColor(part.color)))
                    Spacer(Modifier.width(6.dp))
                    Column {
                        val fg = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        Text("${itemNumbers[pl.id] ?: ""}  ${part.name}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Units.size(part.sizeMm, unit, teardown.envelope.tolerancePct), style = DataText.caption, color = fg.copy(alpha = 0.75f), maxLines = 1)
                    }
                }
            }
        }
        if (anchors.isEmpty() && photo != null) {
            Text(
                "No parts were located in the photo. Open Diagram or Parts to explore.",
                Modifier.align(Alignment.BottomCenter).padding(16.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
