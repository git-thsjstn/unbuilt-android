package app.unbuilt.ui.remix

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.unbuilt.AppContainer
import app.unbuilt.ai.AiException
import app.unbuilt.ai.Claude
import app.unbuilt.ai.GeminiImageClient
import app.unbuilt.ai.Prompts
import app.unbuilt.ai.Remixer
import app.unbuilt.data.Project
import app.unbuilt.data.db.Origin
import app.unbuilt.data.secure.SecretKind
import app.unbuilt.data.settings.AppSettings
import app.unbuilt.data.settings.ClaudeModel
import app.unbuilt.drawing.DrawingStyle
import app.unbuilt.drawing.SheetComposer
import app.unbuilt.drawing.SheetOptions
import app.unbuilt.export.ExportResult
import app.unbuilt.export.Exporter
import app.unbuilt.render.SheetRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

enum class RemixTab(val label: String) { STYLES("Styles"), CONCEPT("Concept"), ART("AI art") }

/** Creative themes offered as one-tap presets. The text is what Claude receives. */
data class Theme(val name: String, val blurb: String, val prompt: String)

val THEMES = listOf(
    Theme("Steampunk", "Brass, steam and clockwork", "Steampunk: brass and copper, steam power, clockwork escapements, riveted plates, Victorian ornament"),
    Theme("Solar-punk", "Green tech, living materials", "Solar-punk: solar cells, bio-based materials, moss and wood, repairable modular parts, optimistic and green"),
    Theme("Bio-mech", "Half organism, half machine", "Bio-mechanical: organic tissue fused with machinery, tendons as cables, chitin plating, grown circuitry"),
    Theme("Toy kit", "Chunky snap-together kit", "Children's construction toy: chunky snap-fit plastic parts in bright primary colours, oversized screws, safe rounded edges"),
    Theme("Deep sea", "Pressure-proof explorer", "Deep-sea edition: pressure hull, titanium and syntactic foam, sealed thrusters, bioluminescent markers"),
    Theme("Space-age", "Built for orbit", "Space-age: built for orbit, radiation shielding, gold foil insulation, redundant systems, zero-g fixtures"),
    Theme("Art deco", "1930s streamline luxury", "Art deco: 1930s streamline styling, chrome, bakelite and lacquer, stepped geometric forms"),
    Theme("Cyberpunk", "Neon, chrome, aftermarket", "Cyberpunk: neon accents, carbon fibre, aftermarket mods, exposed wiring, holographic displays"),
    Theme("Medieval", "Forged in a workshop", "Medieval workshop: forged iron, oak, leather straps, water or animal power, hand-cut gears"),
    Theme("Miniature", "Pocket-sized remake", "Miniaturised pocket edition: shrink the whole design to fit in a pocket, integrate parts, keep it functional"),
)

/** Art direction presets for the image model. */
val ART_STYLES = listOf(
    "Vintage technical poster, muted inks on cream paper",
    "Watercolour cutaway with ink linework",
    "Retro sci-fi paperback cover",
    "Studio product render, soft shadows",
    "Isometric pixel art",
    "Claymation diorama",
    "Japanese woodblock print",
    "Chalkboard sketch",
)

val ASPECTS = listOf("1:1", "4:3", "3:4", "16:9", "9:16")

sealed interface ConceptState {
    data object Idle : ConceptState
    data class Working(val theme: String, val subject: String? = null, val parts: Int = 0) : ConceptState
    data class Failed(val message: String, val keyProblem: Boolean) : ConceptState
}

sealed interface ArtState {
    data object Idle : ArtState
    data object Working : ArtState
    data class Ready(val bitmap: Bitmap, val png: ByteArray, val caption: String, val saved: Boolean = false) : ArtState
    data class Failed(val message: String, val keyProblem: Boolean) : ArtState
}

@OptIn(ExperimentalCoroutinesApi::class)
class RemixViewModel(private val c: AppContainer, val id: String) : ViewModel() {

    val tab = MutableStateFlow(RemixTab.STYLES)
    val project: StateFlow<Project?> = c.projects.project(id).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val settings: StateFlow<AppSettings> = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val keys: StateFlow<Set<SecretKind>> = c.vault.present.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val variants: StateFlow<List<Project>> = c.projects.variants(id).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** One preview per drawing style, of the exploded sheet. */
    val previews: StateFlow<Map<String, Bitmap>> = project.filterNotNull()
        .distinctUntilChanged { a, b -> a.entity.updatedAt == b.entity.updatedAt }
        .mapLatest { p ->
            val sheets = SheetComposer(p.teardown, SheetOptions(variantLabel = p.entity.remixTheme ?: "")).all()
            val sheet = sheets.getOrElse(1) { sheets.first() }
            DrawingStyle.ALL.associate { s -> s.id to SheetRenderer(s).toBitmap(sheet, 640) }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val existingArt: StateFlow<Bitmap?> = project.filterNotNull()
        .map { it.entity.artFile to it }
        .distinctUntilChanged { a, b -> a.first == b.first && a.second.entity.updatedAt == b.second.entity.updatedAt }
        .mapLatest { (_, p) -> withContext(Dispatchers.IO) { c.projects.loadArt(p) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val concept = MutableStateFlow<ConceptState>(ConceptState.Idle)
    val art = MutableStateFlow<ArtState>(ArtState.Idle)
    private val _opened = MutableSharedFlow<String>(extraBufferCapacity = 1)
    /** Emits the id of a newly created variant to open. */
    val opened: SharedFlow<String> = _opened

    private var conceptJob: Job? = null
    private var artJob: Job? = null
    private val exporter = Exporter(c.context)

    fun setTab(t: RemixTab) { tab.value = t }

    fun setStyle(styleId: String) = viewModelScope.launch { c.projects.setStyle(id, styleId) }

    fun remix(theme: String) {
        val p = project.value ?: return
        val clean = theme.trim().ifEmpty { return }
        conceptJob?.cancel()
        concept.value = ConceptState.Working(clean)
        conceptJob = viewModelScope.launch {
            try {
                val key = c.vault.get(SecretKind.ANTHROPIC)
                    ?: throw AiException("Add your Anthropic API key in Settings to remix.", AiException.Kind.NO_KEY)
                val s = c.settings.settings.first()
                val t = Remixer(Claude(key)).remix(p.teardown, clean, ClaudeModel.byId(s.claudeModel), s.depth) { prog ->
                    concept.value = ConceptState.Working(clean, prog.subject, prog.parts)
                }
                val newId = c.projects.create(t, Origin.REMIX, parentId = p.id, remixTheme = clean.take(80), styleId = p.entity.styleId)
                concept.value = ConceptState.Idle
                _opened.tryEmit(newId)
            } catch (e: CancellationException) {
                concept.value = ConceptState.Idle
                throw e
            } catch (e: AiException) {
                concept.value = ConceptState.Failed(e.message ?: "Remix failed", e.kind == AiException.Kind.NO_KEY || e.kind == AiException.Kind.BAD_KEY)
            } catch (e: Exception) {
                concept.value = ConceptState.Failed(e.message ?: "Remix failed", false)
            }
        }
    }

    fun cancelRemix() { conceptJob?.cancel() }

    fun generateArt(style: String, exploded: Boolean, useReference: Boolean, aspect: String) {
        val p = project.value ?: return
        artJob?.cancel()
        art.value = ArtState.Working
        artJob = viewModelScope.launch {
            try {
                val key = c.vault.get(SecretKind.GEMINI)
                    ?: throw AiException("Add your Gemini API key in Settings to generate art.", AiException.Kind.NO_KEY)
                val s = c.settings.settings.first()
                val reference = if (useReference) withContext(Dispatchers.IO) {
                    c.projects.loadPhoto(p, 1536)?.let { bmp -> ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray() }
                } else null
                val img = GeminiImageClient(key).generate(
                    model = s.geminiModel.ifBlank { AppSettings.DEFAULT_GEMINI_IMAGE_MODEL },
                    prompt = Prompts.artPrompt(p.teardown, style, exploded),
                    reference = reference,
                    aspectRatio = aspect,
                )
                val (bmp, png) = withContext(Dispatchers.Default) {
                    val b = BitmapFactory.decodeByteArray(img.bytes, 0, img.bytes.size) ?: error("Gemini sent an image Android can't decode")
                    val bytes = if (img.mime == "image/png") img.bytes
                    else ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                    b to bytes
                }
                art.value = ArtState.Ready(bmp, png, img.caption)
            } catch (e: CancellationException) {
                art.value = ArtState.Idle
                throw e
            } catch (e: AiException) {
                art.value = ArtState.Failed(e.message ?: "Generation failed", e.kind == AiException.Kind.NO_KEY || e.kind == AiException.Kind.BAD_KEY)
            } catch (e: Exception) {
                art.value = ArtState.Failed(e.message ?: "Generation failed", false)
            }
        }
    }

    fun cancelArt() { artJob?.cancel() }

    fun saveArt() {
        val a = art.value as? ArtState.Ready ?: return
        viewModelScope.launch {
            c.projects.setArt(id, a.png)
            art.value = a.copy(saved = true)
        }
    }

    fun discardArt() { art.value = ArtState.Idle }

    /** Writes the art to the export cache and returns a share intent for it. */
    suspend fun shareArt(bitmap: Bitmap? = null): Intent? = withContext(Dispatchers.IO) {
        val p = project.value ?: return@withContext null
        val bytes = (art.value as? ArtState.Ready)?.png
            ?: bitmap?.let { b -> ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() }
            ?: return@withContext null
        val name = Exporter.slug(p.title) + "-art.png"
        val f = File(File(c.context.cacheDir, "exports").apply { mkdirs() }, name)
        f.writeBytes(bytes)
        exporter.shareIntent(ExportResult(f, "image/png", name))
    }
}
