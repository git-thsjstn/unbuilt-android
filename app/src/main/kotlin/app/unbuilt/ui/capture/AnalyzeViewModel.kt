package app.unbuilt.ui.capture

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.unbuilt.AppContainer
import app.unbuilt.ai.AiException
import app.unbuilt.ai.AnalysisEvent
import app.unbuilt.ai.Analyzer
import app.unbuilt.ai.Claude
import app.unbuilt.ai.ImageResize
import app.unbuilt.ai.Stage
import app.unbuilt.data.db.Origin
import app.unbuilt.data.secure.SecretKind
import app.unbuilt.data.settings.ClaudeModel
import app.unbuilt.model.Envelope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class AnalyzeUi(
    val stage: Stage = Stage.SENDING,
    val subject: String? = null,
    val parts: Int = 0,
    val photo: Bitmap? = null,
    val modelLabel: String = "",
    val error: String? = null,
    val errorKind: AiException.Kind? = null,
    val doneId: String? = null,
    val warnings: List<String> = emptyList(),
)

class AnalyzeViewModel(
    private val container: AppContainer,
    private val imagePath: String,
    private val hint: String?,
    private val measured: Envelope?,
    private val replaceId: String?,
) : ViewModel() {

    private val _ui = MutableStateFlow(AnalyzeUi())
    val ui: StateFlow<AnalyzeUi> = _ui
    private var job: Job? = null

    init { start() }

    fun retry() = start()

    fun cancel() { job?.cancel() }

    private fun start() {
        job?.cancel()
        _ui.update { AnalyzeUi(photo = it.photo, modelLabel = it.modelLabel) }
        job = viewModelScope.launch {
            try {
                val key = container.vault.get(SecretKind.ANTHROPIC)
                    ?: throw AiException("Add your Anthropic API key in Settings to analyse photos.", AiException.Kind.NO_KEY)
                val settings = container.settings.settings.first()
                val model = ClaudeModel.byId(settings.claudeModel)
                _ui.update { it.copy(modelLabel = "${model.label} · ${settings.depth.label}") }

                val prepared = withContext(Dispatchers.Default) {
                    runCatching { ImageResize.prepare(File(imagePath)) }.getOrElse {
                        throw AiException("That photo couldn't be opened.", AiException.Kind.BAD_OUTPUT, it)
                    }
                }
                _ui.update { it.copy(photo = prepared.bitmap) }

                Analyzer(Claude(key)).analyze(prepared, hint, measured, model, settings.depth).collect { ev ->
                    when (ev) {
                        is AnalysisEvent.Progress -> _ui.update {
                            it.copy(stage = ev.stage, subject = ev.subject ?: it.subject, parts = maxOf(it.parts, ev.parts))
                        }
                        is AnalysisEvent.Done -> {
                            var t = ev.teardown
                            // If a server-side fallback answered, say which model wrote the teardown.
                            if (!ev.model.startsWith(model.id)) t = t.copy(notes = t.notes + "Analysed by ${ev.model} after a fallback.")
                            val id = if (replaceId != null) {
                                container.projects.updateSpec(replaceId, t); replaceId
                            } else {
                                container.projects.create(t, Origin.SCAN, photo = prepared.bitmap)
                            }
                            _ui.update { it.copy(doneId = id, subject = t.subject.name, parts = t.parts.size, warnings = ev.warnings) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiException) {
                _ui.update { it.copy(error = e.message, errorKind = e.kind) }
            } catch (e: Exception) {
                _ui.update { it.copy(error = e.message ?: "Something went wrong.", errorKind = AiException.Kind.SERVER) }
            }
        }
    }
}
