package app.unbuilt.ui.three

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.unbuilt.model.Teardown
import app.unbuilt.ui.components.ValueSlider
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics
import app.unbuilt.ui.project.ProjectUi
import app.unbuilt.ui.project.ProjectViewModel
import app.unbuilt.ui.theme.DataText
import io.github.sceneview.RenderInvalidator
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberOnGestureListener
import kotlin.math.roundToInt

/** Interactive exploded 3D view: orbit, pinch, explode, peel shells, isolate layers, tap parts. */
@Composable
fun ModelTab(t: Teardown, ui: ProjectUi, vm: ProjectViewModel?) {
    val haptic = haptics()
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val invalidator = remember { RenderInvalidator() }
    // Normalise the model to ~0.6 scene units so every object frames the same way.
    val k = (0.6 / t.envelope.maxMm.coerceAtLeast(1.0)).toFloat()
    val manipulator = rememberCameraManipulator(orbitHomePosition = Position(0.55f, 0.42f, 1.05f), targetPosition = Position(0f, 0f, 0f), key = t.subject.name)
    val accent = MaterialTheme.colorScheme.primary
    val gestures = rememberOnGestureListener(onSingleTapConfirmed = { _, node ->
        val id = node?.name?.takeIf { n -> t.part(n) != null }
        haptic(if (id != null) Haptic.TAP else Haptic.TICK)
        vm?.select(id)
    })

    Box(Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            materialLoader = materialLoader,
            renderInvalidator = invalidator,
            autoCenterContent = false,
            cameraManipulator = manipulator,
            onGestureListener = gestures,
        ) {
            TeardownNodes(
                t, k,
                SceneLook(ui.explode, ui.hiddenLayers, ui.xray, ui.cutaway, ui.selected, accent),
                invalidator = invalidator,
            )
        }
        Controls(t, ui, vm, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun Controls(t: Teardown, ui: ProjectUi, vm: ProjectViewModel?, modifier: Modifier) {
    val haptic = haptics()
    var lastDetent by remember { mutableIntStateOf((ui.explode * 4).roundToInt()) }
    var layersOpen by remember { mutableStateOf(false) }
    Surface(
        modifier.fillMaxWidth().padding(12.dp).padding(bottom = if (ui.selected != null) 300.dp else 0.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("EXPLODE", style = DataText.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                ValueSlider(
                    ui.explode,
                    { v ->
                        val d = (v * 4).roundToInt()
                        // A detent at every quarter so the slider feels notched.
                        if (d != lastDetent && kotlin.math.abs(v * 4 - d) < 0.06f) { haptic(Haptic.DETENT); lastDetent = d }
                        vm?.setExplode(v)
                    },
                    Modifier.weight(1f),
                    onValueChangeFinished = { haptic(Haptic.GESTURE_END) },
                )
                Spacer(Modifier.width(8.dp))
                Text("${(ui.explode * 100).roundToInt()}%", style = DataText.caption, modifier = Modifier.width(36.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(ui.xray, { haptic(if (!ui.xray) Haptic.TOGGLE_ON else Haptic.TOGGLE_OFF); vm?.setXray(!ui.xray) }, label = { Text("X-ray") },
                    leadingIcon = { Icon(if (ui.xray) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, null, Modifier.size(FilterChipDefaults.IconSize)) })
                if (t.parts.any { it.isShell }) {
                    FilterChip(ui.cutaway, { haptic(if (!ui.cutaway) Haptic.TOGGLE_ON else Haptic.TOGGLE_OFF); vm?.setCutaway(!ui.cutaway) }, label = { Text("Cutaway") },
                        leadingIcon = { Icon(Icons.Rounded.ContentCut, null, Modifier.size(FilterChipDefaults.IconSize)) })
                }
                FilterChip(layersOpen || ui.hiddenLayers.isNotEmpty(), { haptic(Haptic.TICK); layersOpen = !layersOpen },
                    label = { Text(if (ui.hiddenLayers.isEmpty()) "Layers" else "Layers · ${ui.hiddenLayers.size} hidden") },
                    leadingIcon = { Icon(Icons.Rounded.Layers, null, Modifier.size(FilterChipDefaults.IconSize)) })
            }
            if (layersOpen) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(t.layers) { l ->
                        val shown = l !in ui.hiddenLayers
                        FilterChip(shown, { haptic(if (shown) Haptic.TOGGLE_OFF else Haptic.TOGGLE_ON); vm?.toggleLayer(l) }, label = { Text(l, style = MaterialTheme.typography.labelSmall) })
                    }
                }
            }
        }
    }
}
