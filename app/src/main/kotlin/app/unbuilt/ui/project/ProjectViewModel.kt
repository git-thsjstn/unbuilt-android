package app.unbuilt.ui.project

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.unbuilt.AppContainer
import app.unbuilt.data.Project
import app.unbuilt.data.settings.AppSettings
import app.unbuilt.drawing.DrawingStyle
import app.unbuilt.drawing.Sheet
import app.unbuilt.drawing.SheetComposer
import app.unbuilt.drawing.SheetOptions
import app.unbuilt.export.ExportRequest
import app.unbuilt.export.ExportResult
import app.unbuilt.export.Exporter
import app.unbuilt.model.Envelope
import app.unbuilt.model.MeasureSource
import app.unbuilt.model.TeardownValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

enum class ProjectTab(val label: String) { OVERLAY("Overlay"), DIAGRAM("Diagram"), MODEL("3D"), AR("AR"), PARTS("Parts") }

data class ProjectUi(
    val tab: ProjectTab = ProjectTab.OVERLAY,
    val selected: String? = null,
    val explode: Float = 0.5f,
    val sheetIndex: Int = 0,
    val hiddenLayers: Set<String> = emptySet(),
    val xray: Boolean = false,
    val cutaway: Boolean = false,
    val showLabels: Boolean = true,
)

data class SheetSet(val composer: SheetComposer, val sheets: List<Sheet>, val style: DrawingStyle)

sealed interface ExportStatus {
    data object Idle : ExportStatus
    data class Working(val what: String) : ExportStatus
    data class Ready(val result: ExportResult, val share: Boolean) : ExportStatus
    data class Failed(val message: String) : ExportStatus
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectViewModel(private val c: AppContainer, val id: String, initialTab: Int) : ViewModel() {
    val ui = MutableStateFlow(ProjectUi(tab = ProjectTab.entries.getOrElse(initialTab) { ProjectTab.OVERLAY }))
    val exportStatus = MutableStateFlow<ExportStatus>(ExportStatus.Idle)
    private val exporter = Exporter(c.context)

    val project: StateFlow<Project?> = c.projects.project(id).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val settings: StateFlow<AppSettings> = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    /** Photo is decoded once per file change. */
    val photo: StateFlow<Bitmap?> = project.filterNotNull()
        .map { it.entity.photoFile to it }
        .distinctUntilChanged { a, b -> a.first == b.first }
        .mapLatest { (_, p) -> withContext(Dispatchers.IO) { c.projects.loadPhoto(p) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val art: StateFlow<Bitmap?> = project.filterNotNull()
        .map { it.entity.artFile to it }
        .distinctUntilChanged { a, b -> a.first == b.first && a.second.entity.updatedAt == b.second.entity.updatedAt }
        .mapLatest { (_, p) -> withContext(Dispatchers.IO) { c.projects.loadArt(p) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val sheets: StateFlow<SheetSet?> = combine(project.filterNotNull(), settings, photo) { p, s, ph -> Triple(p, s, ph) }
        .distinctUntilChanged { a, b ->
            a.first.entity.updatedAt == b.first.entity.updatedAt && a.first.entity.styleId == b.first.entity.styleId &&
                a.second.unit == b.second.unit && a.second.projection == b.second.projection && a.second.paper == b.second.paper &&
                a.second.author == b.second.author && (a.third == null) == (b.third == null)
        }
        .mapLatest { (p, s, ph) ->
            val opts = SheetOptions(
                paper = s.paper, unit = s.unit, projection = s.projection,
                drawingNumber = "UB-" + p.id.take(6).uppercase(),
                date = LocalDate.now().toString(),
                author = s.author.ifBlank { "Unbuilt" },
                variantLabel = p.entity.remixTheme ?: "",
            )
            val composer = SheetComposer(p.teardown, opts)
            val all = composer.all(includeOverlay = ph != null, photo = ph?.let { SheetComposer.PhotoInfo(it.width, it.height) })
            SheetSet(composer, all, DrawingStyle.byId(p.entity.styleId))
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setTab(t: ProjectTab) = ui.update { it.copy(tab = t) }
    fun select(id: String?) = ui.update { it.copy(selected = if (it.selected == id) null else id) }
    fun selectExact(id: String?) = ui.update { it.copy(selected = id) }
    fun setExplode(v: Float) = ui.update { it.copy(explode = v.coerceIn(0f, 1f)) }
    fun setSheet(i: Int) = ui.update { it.copy(sheetIndex = i) }
    fun toggleLayer(l: String) = ui.update { it.copy(hiddenLayers = if (l in it.hiddenLayers) it.hiddenLayers - l else it.hiddenLayers + l) }
    fun setXray(v: Boolean) = ui.update { it.copy(xray = v) }
    fun setCutaway(v: Boolean) = ui.update { it.copy(cutaway = v) }
    fun setLabels(v: Boolean) = ui.update { it.copy(showLabels = v) }

    fun setStyle(styleId: String) = viewModelScope.launch { c.projects.setStyle(id, styleId) }
    fun rename(title: String) = viewModelScope.launch { c.projects.rename(id, title) }
    fun toggleFavorite() = viewModelScope.launch { c.projects.toggleFavorite(id) }
    fun delete() = viewModelScope.launch { c.projects.delete(id) }

    /** User-entered overall size: rescales every part proportionally and marks the envelope USER. */
    fun setEnvelope(w: Double, h: Double, d: Double, source: MeasureSource = MeasureSource.USER, tolerancePct: Double = 2.0) = viewModelScope.launch {
        val p = project.value ?: return@launch
        val measured = Envelope(w, h, d, source, tolerancePct)
        c.projects.updateSpec(id, TeardownValidator.rescaleTo(p.teardown, measured))
    }

    fun export(req: ExportRequest, share: Boolean) = viewModelScope.launch {
        val p = project.value ?: return@launch
        val set = sheets.value ?: return@launch
        exportStatus.value = ExportStatus.Working(req.format.label)
        exportStatus.value = try {
            val r = exporter.export(p.teardown, p.title, set.sheets, set.composer, req, photo.value)
            ExportStatus.Ready(r, share)
        } catch (e: OutOfMemoryError) {
            ExportStatus.Failed("Not enough memory for that size — try a smaller resolution.")
        } catch (e: Exception) {
            ExportStatus.Failed(e.message ?: "Export failed")
        }
    }

    fun saveExport(r: ExportResult, uri: android.net.Uri) = viewModelScope.launch {
        exportStatus.value = try { exporter.saveTo(r, uri); ExportStatus.Idle } catch (e: Exception) { ExportStatus.Failed(e.message ?: "Save failed") }
    }

    fun shareIntent(r: ExportResult) = exporter.shareIntent(r)
    fun clearExport() { exportStatus.value = ExportStatus.Idle }
}
