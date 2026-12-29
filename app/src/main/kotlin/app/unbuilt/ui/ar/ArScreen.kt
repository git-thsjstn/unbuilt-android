package app.unbuilt.ui.ar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.unbuilt.ar.Measure
import app.unbuilt.ar.P3
import app.unbuilt.data.Project
import app.unbuilt.model.Envelope
import app.unbuilt.model.LengthUnit
import app.unbuilt.model.Units
import app.unbuilt.ui.components.SourceBadge
import app.unbuilt.ui.components.ValueSlider
import app.unbuilt.ui.components.hexColor
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics
import app.unbuilt.ui.three.SceneLook
import app.unbuilt.ui.three.TeardownNodes
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.rememberARCameraStream
import io.github.sceneview.ar.rememberHostLifecycle
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberOnGestureListener

enum class ArMode { VIEW, MEASURE }
private enum class MeasureTool { BOX, RULER }

data class ArActions(
    val onBack: () -> Unit,
    /** Called with a measured envelope; [reanalyse] asks for a fresh Claude pass using it. */
    val onMeasured: (Envelope, reanalyse: Boolean) -> Unit,
)

/** Holds the newest AR frame without triggering recomposition. */
private class FrameRef { var frame: Frame? = null; var frames = 0 }

private fun Anchor.p3() = P3(pose.tx(), pose.ty(), pose.tz())

/** Picks the best surface under a screen point: a tracked plane first, then an oriented feature point. */
private fun Frame.surfaceHit(x: Float, y: Float): HitResult? = hitTest(x, y).firstOrNull { h ->
    when (val t = h.trackable) {
        is Plane -> t.trackingState == TrackingState.TRACKING && t.isPoseInPolygon(h.hitPose)
        is Point -> t.orientationMode == Point.OrientationMode.ESTIMATED_SURFACE_NORMAL
        else -> false
    }
}

/**
 * Real-time AR: place the exploded teardown at real scale on a surface and
 * tap parts to highlight them, or measure a real object's envelope.
 */
@Composable
fun ArScreen(
    project: Project?,
    unit: LengthUnit,
    startMode: ArMode,
    canAnalyse: Boolean,
    actions: ArActions,
) {
    val haptic = haptics()
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val cameraStream = rememberARCameraStream(materialLoader)
    val frameRef = remember { FrameRef() }
    val accent = MaterialTheme.colorScheme.primary

    var mode by remember { mutableStateOf(if (project == null) ArMode.MEASURE else startMode) }
    var tracking by remember { mutableStateOf<TrackingFailureReason?>(null) }
    var surfaces by remember { mutableStateOf(false) }
    var occlusion by remember { mutableStateOf(true) }

    // View mode
    var modelAnchor by remember { mutableStateOf<Anchor?>(null) }
    var explode by remember { mutableFloatStateOf(0.35f) }
    var yaw by remember { mutableFloatStateOf(0f) }
    var selected by remember { mutableStateOf<String?>(null) }
    var xray by remember { mutableStateOf(false) }

    // Measure mode
    var tool by remember { mutableStateOf(MeasureTool.BOX) }
    val points = remember { mutableStateListOf<Anchor>() }
    var heightT by remember { mutableFloatStateOf(Measure.sliderFromHeight(100.0)) }

    fun clearMeasure() { points.forEach { it.detach() }; points.clear() }
    DisposableEffect(Unit) { onDispose { modelAnchor?.detach(); points.forEach { it.detach() } } }

    val markerMat = remember(materialLoader) { materialLoader.createColorInstance(accent, metallic = 0f, roughness = 0.4f, reflectance = 0.5f) }
    val boxMat = remember(materialLoader) { materialLoader.createColorInstance(accent.copy(alpha = 0.28f), metallic = 0f, roughness = 0.2f, reflectance = 0.5f) }
    DisposableEffect(materialLoader) {
        onDispose { materialLoader.destroyMaterialInstance(markerMat); materialLoader.destroyMaterialInstance(boxMat) }
    }
    SideEffect { cameraStream.isDepthOcclusionEnabled = occlusion }

    val box: Measure.Box? = if (tool == MeasureTool.BOX && points.size >= 3) {
        Measure.box(points[0].p3(), points[1].p3(), points[2].p3(), Measure.heightFromSlider(heightT))
    } else null
    val rulerMm: Double? = if (tool == MeasureTool.RULER && points.size >= 2) Measure.distanceMm(points[0].p3(), points[1].p3()) else null

    val gestures = rememberOnGestureListener(onSingleTapConfirmed = { e, node ->
        val frame = frameRef.frame ?: return@rememberOnGestureListener
        when (mode) {
            ArMode.VIEW -> {
                val partId = generateSequence(node) { it.parent }.firstNotNullOfOrNull { n -> n.name?.takeIf { id -> project?.teardown?.part(id) != null } }
                when {
                    partId != null -> { haptic(Haptic.TICK); selected = if (selected == partId) null else partId }
                    modelAnchor == null -> frame.surfaceHit(e.x, e.y)?.let { hit ->
                        modelAnchor = hit.createAnchor(); haptic(Haptic.CONFIRM)
                    } ?: haptic(Haptic.REJECT)
                    else -> selected = null
                }
            }
            ArMode.MEASURE -> {
                val needed = if (tool == MeasureTool.BOX) 3 else 2
                val hit = frame.surfaceHit(e.x, e.y)
                if (hit == null) { haptic(Haptic.REJECT); return@rememberOnGestureListener }
                if (points.size < needed) {
                    points += hit.createAnchor(); haptic(Haptic.DETENT)
                } else if (tool == MeasureTool.BOX) {
                    // A fourth tap on the object's top sets the height directly.
                    val top = hit.hitPose.ty() - points[0].pose.ty()
                    if (top > 0.003f) { heightT = Measure.sliderFromHeight(top * 1000.0); haptic(Haptic.DETENT) }
                }
            }
        }
    })

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            materialLoader = materialLoader,
            cameraStream = cameraStream,
            planeRenderer = modelAnchor == null || mode == ArMode.MEASURE,
            depthMode = if (occlusion) Config.DepthMode.AUTOMATIC else null,
            lifecycle = rememberHostLifecycle(),
            onSessionUpdated = { session, frame ->
                frameRef.frame = frame
                if (frameRef.frames++ % 30 == 0) {
                    val found = session.getAllTrackables(Plane::class.java).any { it.trackingState == TrackingState.TRACKING }
                    if (found != surfaces) surfaces = found
                }
            },
            onTrackingFailureChanged = { tracking = it },
            onGestureListener = gestures,
        ) {
            if (mode == ArMode.VIEW && project != null) {
                modelAnchor?.let { a ->
                    AnchorNode(anchor = a) {
                        Node(rotation = Rotation(y = yaw)) {
                            TeardownNodes(
                                t = project.teardown,
                                metersPerMm = 0.001f,
                                look = SceneLook(explode = explode, xray = xray, selected = selected, accent = accent),
                                // Sit the envelope on the surface instead of half-buried in it.
                                origin = Position(0f, (project.teardown.envelope.heightMm * 0.0005).toFloat(), 0f),
                            )
                        }
                    }
                }
            }
            if (mode == ArMode.MEASURE) {
                points.forEach { a -> AnchorNode(anchor = a) { SphereNode(radius = 0.006f, materialInstance = markerMat) } }
                if (rulerMm != null) LineNode(start = points[0].p3().pos(), end = points[1].p3().pos(), materialInstance = markerMat)
                box?.let { b ->
                    val h = (b.heightMm / 1000.0).toFloat()
                    CubeNode(
                        size = Size((b.widthMm / 1000.0).toFloat(), h, (b.depthMm / 1000.0).toFloat()),
                        materialInstance = boxMat,
                        position = Position(b.baseCenter.x, b.baseCenter.y + h / 2, b.baseCenter.z),
                        rotation = Rotation(y = Math.toDegrees(b.yawRad.toDouble()).toFloat()),
                    )
                }
            }
        }

        // Top bar
        Row(
            Modifier.fillMaxWidth().systemBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = { haptic(Haptic.TAP); actions.onBack() },
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.Black.copy(alpha = 0.45f), contentColor = Color.White),
            ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Spacer(Modifier.width(8.dp))
            if (project != null) {
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                    ArMode.entries.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = mode == m, onClick = { haptic(Haptic.TICK); mode = m },
                            shape = SegmentedButtonDefaults.itemShape(i, ArMode.entries.size),
                        ) { Text(if (m == ArMode.VIEW) "Inspect" else "Measure") }
                    }
                }
            } else {
                Text("Measure the object", Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = occlusion, onClick = { haptic(if (!occlusion) Haptic.TOGGLE_ON else Haptic.TOGGLE_OFF); occlusion = !occlusion },
                label = { Text("Occlusion") },
            )
        }

        // Coaching message
        val coach = coaching(tracking, surfaces, mode, modelAnchor != null, tool, points.size)
        AnimatedVisibility(coach != null, Modifier.align(Alignment.Center), enter = fadeIn(), exit = fadeOut()) {
            Surface(color = Color.Black.copy(alpha = 0.6f), shape = RoundedCornerShape(16.dp)) {
                Text(
                    coach.orEmpty(), Modifier.padding(horizontal = 16.dp, vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = Color.White, style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        if (mode == ArMode.MEASURE && points.size < (if (tool == MeasureTool.BOX) 3 else 2)) {
            Box(Modifier.align(Alignment.Center).size(10.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.85f)))
        }

        // Bottom panel
        Surface(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().systemBarsPadding().padding(12.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
        ) {
            AnimatedContent(mode, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "arMode") { m ->
                Column(Modifier.padding(16.dp)) {
                    when (m) {
                        ArMode.VIEW -> ViewPanel(
                            project = project, unit = unit, placed = modelAnchor != null, explode = explode, yaw = yaw, xray = xray, selected = selected,
                            onExplode = { explode = it }, onYaw = { yaw = it }, onXray = { xray = it },
                            onMove = { modelAnchor?.detach(); modelAnchor = null; selected = null; haptic(Haptic.TAP) },
                        )
                        ArMode.MEASURE -> MeasurePanel(
                            tool = tool, points = points.size, box = box, rulerMm = rulerMm, unit = unit, heightT = heightT, canAnalyse = canAnalyse,
                            onTool = { tool = it; clearMeasure() },
                            onHeight = { heightT = it },
                            onUndo = { points.removeLastOrNull()?.detach(); haptic(Haptic.TAP) },
                            onReset = { clearMeasure(); haptic(Haptic.TAP) },
                            onUse = { b, again -> haptic(Haptic.SUCCESS); actions.onMeasured(Measure.envelope(b), again) },
                        )
                    }
                }
            }
        }
    }
}

private fun P3.pos() = Position(x, y, z)

private fun coaching(reason: TrackingFailureReason?, surfaces: Boolean, mode: ArMode, placed: Boolean, tool: MeasureTool, points: Int): String? = when {
    reason == TrackingFailureReason.INSUFFICIENT_LIGHT -> "Too dark. Turn on a light."
    reason == TrackingFailureReason.EXCESSIVE_MOTION -> "Slow down. Move the phone gently."
    reason == TrackingFailureReason.INSUFFICIENT_FEATURES -> "Point at a textured surface."
    reason == TrackingFailureReason.CAMERA_UNAVAILABLE -> "Camera is busy in another app."
    reason != null && reason != TrackingFailureReason.NONE -> "Tracking lost. Move the phone slowly."
    !surfaces -> "Move your phone slowly to find surfaces"
    mode == ArMode.VIEW && !placed -> "Tap a surface to place the model"
    mode == ArMode.MEASURE && tool == MeasureTool.BOX && points == 0 -> "Tap a bottom corner of the object"
    mode == ArMode.MEASURE && tool == MeasureTool.BOX && points == 1 -> "Tap the next corner along its width"
    mode == ArMode.MEASURE && tool == MeasureTool.BOX && points == 2 -> "Tap a corner along its depth"
    mode == ArMode.MEASURE && tool == MeasureTool.RULER && points < 2 -> if (points == 0) "Tap the first point" else "Tap the second point"
    else -> null
}

@Composable
private fun ViewPanel(
    project: Project?, unit: LengthUnit, placed: Boolean, explode: Float, yaw: Float, xray: Boolean, selected: String?,
    onExplode: (Float) -> Unit, onYaw: (Float) -> Unit, onXray: (Boolean) -> Unit, onMove: () -> Unit,
) {
    val haptic = haptics()
    val t = project?.teardown ?: return
    val part = selected?.let { t.part(it) }
    if (part != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(hexColor(part.color)))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(part.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(Units.size(part.sizeMm, unit, t.envelope.tolerancePct), style = MaterialTheme.typography.bodySmall)
            }
            SourceBadge(part.dimensionSource)
        }
        if (part.function.isNotBlank()) Text(part.function, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
        Spacer(Modifier.height(8.dp))
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.subject.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("True scale · ${Units.size(t.envelope.size, unit, t.envelope.tolerancePct)}", style = MaterialTheme.typography.bodySmall)
            }
            SourceBadge(t.envelope.source, tolerancePct = t.envelope.tolerancePct)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            if (placed) "Tap a part to highlight it." else "Internal parts are scaled AI estimates; only the outer size can be measured.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
    }
    LabeledSlider("Explode", "${(explode * 100).toInt()}%", explode, onExplode, steps = 3)
    LabeledSlider("Rotate", "${yaw.toInt()}°", yaw, onYaw, valueRange = -180f..180f, steps = 7)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(selected = xray, onClick = { haptic(if (!xray) Haptic.TOGGLE_ON else Haptic.TOGGLE_OFF); onXray(!xray) }, label = { Text("X-ray") })
        Spacer(Modifier.weight(1f))
        if (placed) TextButton(onClick = onMove) { Icon(Icons.Rounded.OpenWith, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Move") }
    }
}

@Composable
private fun MeasurePanel(
    tool: MeasureTool, points: Int, box: Measure.Box?, rulerMm: Double?, unit: LengthUnit, heightT: Float, canAnalyse: Boolean,
    onTool: (MeasureTool) -> Unit, onHeight: (Float) -> Unit, onUndo: () -> Unit, onReset: () -> Unit,
    onUse: (Measure.Box, Boolean) -> Unit,
) {
    val haptic = haptics()
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(tool == MeasureTool.BOX, { haptic(Haptic.TICK); onTool(MeasureTool.BOX) }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Box") }
        SegmentedButton(tool == MeasureTool.RULER, { haptic(Haptic.TICK); onTool(MeasureTool.RULER) }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Ruler") }
    }
    Spacer(Modifier.height(12.dp))
    when {
        box != null -> {
            Text(Units.size(app.unbuilt.model.Vec3(box.widthMm, box.heightMm, box.depthMm), unit, null), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text("W × H × D · ±${"%.0f".format(Measure.tolerancePct(box.widthMm, box.heightMm, box.depthMm))}% · AR measured", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            LabeledSlider("Height", Units.length(box.heightMm, unit), heightT, onHeight)
            Text("Drag until the box top meets the object, or tap its top.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onReset) { Text("Reset") }
                Spacer(Modifier.weight(1f))
                if (canAnalyse) FilledTonalButton(onClick = { onUse(box, true) }) { Text("Use & re-analyse") }
                Button(onClick = { onUse(box, false) }) { Text("Use size") }
            }
        }
        rulerMm != null -> {
            Text(Units.length(rulerMm, unit), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text("±${"%.0f".format(Measure.tolerancePct(rulerMm, rulerMm, rulerMm))}% · straight-line distance", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            Row { OutlinedButton(onClick = onReset) { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("New measurement") } }
        }
        else -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (tool == MeasureTool.BOX) "Step ${points + 1} of 4: tap the object's corners on the surface it stands on." else "Tap two points to measure between them.",
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            )
            if (points > 0) TextButton(onClick = onUndo) { Icon(Icons.Rounded.Undo, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Undo") }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    onChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Text(valueText, style = app.unbuilt.ui.theme.DataText.value)
    }
    ValueSlider(value, onChange, valueRange = valueRange, steps = steps)
}
