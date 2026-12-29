package app.unbuilt.ui.project

import android.graphics.Bitmap
import android.graphics.Picture
import androidx.compose.animation.core.animate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import app.unbuilt.drawing.DrawingStyle
import app.unbuilt.drawing.HitTest
import app.unbuilt.drawing.Pt
import app.unbuilt.drawing.Sheet
import app.unbuilt.render.SheetRenderer
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * Zoomable drawing sheet. The sheet is recorded to a [Picture] once (per sheet/style/highlight),
 * so pan and pinch only replay it. Taps hit-test parts in sheet millimetres.
 */
@Composable
fun DiagramView(
    sheet: Sheet,
    style: DrawingStyle,
    images: Map<String, Bitmap>,
    selected: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = haptics()
    val scope = rememberCoroutineScope()
    val picture: Picture = remember(sheet, style, images, selected) { SheetRenderer(style).record(sheet, images, selected) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var lastSnap by remember { mutableFloatStateOf(1f) }

    // Reset the view when switching sheets.
    LaunchedEffect(sheet) { zoom = 1f; pan = Offset.Zero }

    fun fitScale() = if (viewSize.width == 0) 1f else min(viewSize.width / sheet.widthMm.toFloat(), viewSize.height / sheet.heightMm.toFloat())
    fun toSheet(p: Offset): Pt {
        val s = fitScale() * zoom
        val ox = viewSize.width / 2f + pan.x - sheet.widthMm.toFloat() * s / 2
        val oy = viewSize.height / 2f + pan.y - sheet.heightMm.toFloat() * s / 2
        return Pt(((p.x - ox) / s).toDouble(), ((p.y - oy) / s).toDouble())
    }

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { viewSize = it }
            .semantics { contentDescription = "${sheet.title} drawing. Pinch to zoom, tap a part to inspect it." }
            .pointerInput(sheet) {
                detectTransformGestures { centroid, panChange, zoomChange, _ ->
                    val old = zoom
                    val new = (old * zoomChange).coerceIn(0.8f, 12f)
                    // Keep the point under the fingers fixed while zooming.
                    val c = centroid - Offset(viewSize.width / 2f, viewSize.height / 2f)
                    pan = (pan - c) * (new / old) + c + panChange
                    zoom = new
                    // A detent each time the zoom crosses a whole step.
                    if (kotlin.math.floor(new) != kotlin.math.floor(lastSnap)) { haptic(Haptic.DETENT); lastSnap = new }
                }
            }
            .pointerInput(sheet) {
                detectTapGestures(
                    onTap = { p ->
                        val hit = HitTest.partAt(sheet, toSheet(p))
                        haptic(if (hit != null) Haptic.TAP else Haptic.TICK)
                        onSelect(hit)
                    },
                    onDoubleTap = { p ->
                        haptic(Haptic.TICK)
                        scope.launch {
                            val from = zoom
                            val startPan = pan
                            val target = if (from > 1.5f) 1f else 3f
                            val c = p - Offset(viewSize.width / 2f, viewSize.height / 2f)
                            val endPan = if (target == 1f) Offset.Zero else (startPan - c) * (target / from) + c
                            animate(0f, 1f) { f, _ ->
                                zoom = from + (target - from) * f
                                pan = startPan + (endPan - startPan) * f
                            }
                        }
                    },
                )
            },
    ) {
        val bg = MaterialTheme.colorScheme.surfaceContainerLowest
        Canvas(Modifier.fillMaxSize()) {
            drawRect(bg)
            val s = fitScale() * zoom
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                nc.save()
                nc.translate(size.width / 2 + pan.x - sheet.widthMm.toFloat() * s / 2, size.height / 2 + pan.y - sheet.heightMm.toFloat() * s / 2)
                nc.scale(s, s)
                nc.drawPicture(picture)
                nc.restore()
            }
        }
    }
}
