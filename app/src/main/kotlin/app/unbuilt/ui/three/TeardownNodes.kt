package app.unbuilt.ui.three

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import app.unbuilt.mesh.Detail
import app.unbuilt.mesh.MeshFactory
import app.unbuilt.model.Part
import app.unbuilt.model.Teardown
import app.unbuilt.ui.components.hexColor
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import io.github.sceneview.RenderInvalidator
import io.github.sceneview.SceneScope
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.node.Node

/** How the teardown should look right now. */
data class SceneLook(
    val explode: Float = 0f,
    val hiddenLayers: Set<String> = emptySet(),
    val xray: Boolean = false,
    val cutaway: Boolean = false,
    val selected: String? = null,
    val accent: Color = Color(0xFF2F6BFF),
)

private class PartGpu(val full: GpuMesh, val back: GpuMesh?)
private class PartMaterials(val solid: MaterialInstance, val ghost: MaterialInstance)

private val METAL = Regex("steel|alumin|brass|bronze|copper|iron|titanium|gold|silver|chrome|metal|nickel|zinc|tungsten", RegexOption.IGNORE_CASE)

/**
 * Adds one lit mesh node per part. Sizes are in mm; [metersPerMm] sets the scene scale (0.001
 * for real size in AR). Node names are part ids, so taps can be mapped back to parts.
 */
@Composable
fun SceneScope.TeardownNodes(
    t: Teardown,
    metersPerMm: Float,
    look: SceneLook,
    origin: Position = Position(0f, 0f, 0f),
    invalidator: RenderInvalidator? = null,
) {
    val gpu = remember(engine, t) {
        t.parts.associate { p ->
            p.id to PartGpu(
                GpuMesh.build(engine, MeshFactory.forPart(p, Detail.MEDIUM)),
                if (p.isShell) GpuMesh.build(engine, MeshFactory.backHalf(p, Detail.MEDIUM)) else null,
            )
        }
    }
    val mats = remember(materialLoader, t) {
        t.parts.associate { p ->
            val base = hexColor(p.color)
            val metal = METAL.containsMatchIn(p.material)
            p.id to PartMaterials(
                solid = materialLoader.createColorInstance(base, metallic = if (metal) 0.85f else 0f, roughness = if (metal) 0.32f else 0.6f, reflectance = 0.45f).doubleSided(),
                ghost = materialLoader.createColorInstance(base.copy(alpha = 0.18f), metallic = 0f, roughness = 0.2f, reflectance = 0.6f).doubleSided(),
            )
        }
    }
    val highlight = remember(materialLoader, look.accent) {
        materialLoader.createColorInstance(look.accent, metallic = 0.1f, roughness = 0.35f, reflectance = 0.6f).doubleSided()
    }
    // Registered before the nodes, so it is disposed after them: buffers and materials outlive their renderables.
    DisposableEffect(gpu, mats) {
        onDispose {
            gpu.values.forEach { it.full.destroy(engine); it.back?.destroy(engine) }
            mats.values.forEach { materialLoader.destroyMaterialInstance(it.solid); materialLoader.destroyMaterialInstance(it.ghost) }
        }
    }
    DisposableEffect(highlight) { onDispose { materialLoader.destroyMaterialInstance(highlight) } }

    val nodes = remember(t) { HashMap<String, Node>() }
    for (p in t.parts) {
        if (p.layer in look.hiddenLayers) continue
        val g = gpu[p.id] ?: continue
        val m = mats[p.id] ?: continue
        val cut = look.cutaway && g.back != null
        val mesh = if (cut) g.back else g.full
        val material = when {
            p.id == look.selected -> highlight
            look.xray && p.isShell && !cut -> m.ghost
            look.selected != null && look.xray -> m.ghost
            else -> m.solid
        }
        key(p.id, cut) {
            MeshNode(
                primitiveType = RenderableManager.PrimitiveType.TRIANGLES,
                vertexBuffer = mesh.vertexBuffer,
                indexBuffer = mesh.indexBuffer,
                boundingBox = mesh.box,
                materialInstance = material,
                apply = {
                    name = p.id
                    isEditable = false
                    nodes[p.id] = this
                },
            )
        }
    }
    SideEffect {
        val reach = t.envelope.maxMm * look.explode * 1.2
        for (p in t.parts) {
            val n = nodes[p.id] ?: continue
            n.position = position(p, reach, metersPerMm, origin)
            n.scale = Scale(metersPerMm)
        }
        invalidator?.requestRender()
    }
}

private fun position(p: Part, reachMm: Double, k: Float, origin: Position): Position {
    val x = p.positionMm.x + p.explode.x * reachMm
    val y = p.positionMm.y + p.explode.y * reachMm
    val z = p.positionMm.z + p.explode.z * reachMm
    return Position(origin.x + (x * k).toFloat(), origin.y + (y * k).toFloat(), origin.z + (z * k).toFloat())
}

/** Cut shells are open, so their inside faces must render too. */
private fun MaterialInstance.doubleSided() = apply { setCullingMode(Material.CullingMode.NONE) }
