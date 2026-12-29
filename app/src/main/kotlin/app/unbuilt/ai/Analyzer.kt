package app.unbuilt.ai

import app.unbuilt.data.settings.AnalysisDepth
import app.unbuilt.data.settings.ClaudeModel
import app.unbuilt.model.Envelope
import app.unbuilt.model.ImageFrame
import app.unbuilt.model.MeasureSource
import app.unbuilt.model.Point2
import app.unbuilt.model.Teardown
import app.unbuilt.model.TeardownJson
import app.unbuilt.model.TeardownValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlin.math.abs

/** The stages shown while a teardown streams in. */
enum class Stage(val label: String) {
    SENDING("Sending photo"),
    THINKING("Studying the image"),
    IDENTIFYING("Identifying the subject"),
    PARTS("Mapping internal parts"),
    FLOWS("Tracing how it works"),
    FINISHING("Writing notes"),
    CHECKING("Checking geometry"),
}

sealed interface AnalysisEvent {
    data class Progress(val stage: Stage, val subject: String? = null, val parts: Int = 0, val chars: Int = 0) : AnalysisEvent
    data class Done(val teardown: Teardown, val warnings: List<String>, val model: String) : AnalysisEvent
}

/** Reads coarse progress out of partially streamed teardown JSON. */
object StreamProgress {
    private val subjectName = Regex("\"subject\"\\s*:\\s*\\{[^{}]*?\"name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)+)\"")
    private val partId = Regex("\"id\"\\s*:\\s*\"")

    fun of(text: String): AnalysisEvent.Progress {
        val partsAt = text.indexOf("\"parts\"")
        val flowsAt = text.indexOf("\"flows\"")
        val howAt = text.indexOf("\"howItWorks\"")
        val stage = when {
            howAt >= 0 && howAt > partsAt -> Stage.FINISHING
            flowsAt >= 0 && flowsAt > partsAt -> Stage.FLOWS
            partsAt >= 0 -> Stage.PARTS
            else -> Stage.IDENTIFYING
        }
        val parts = if (partsAt >= 0) {
            val end = listOf(flowsAt, howAt).filter { it > partsAt }.minOrNull() ?: text.length
            partId.findAll(text.substring(partsAt, end)).count()
        } else 0
        val name = subjectName.find(text)?.groupValues?.get(1)?.replace("\\\"", "\"")
        return AnalysisEvent.Progress(stage, name, parts, text.length)
    }
}

/** Turns a photo into a teardown with Claude. */
class Analyzer(private val claude: Claude) {

    fun analyze(
        image: ImageResize.Prepared,
        hint: String?,
        measured: Envelope?,
        model: ClaudeModel,
        depth: AnalysisDepth,
    ): Flow<AnalysisEvent> = channelFlow {
        send(AnalysisEvent.Progress(Stage.SENDING))
        var last: AnalysisEvent.Progress? = null
        val result = claude.run(
            Claude.Request(
                model = model,
                depth = depth,
                system = Prompts.ANALYZE_SYSTEM,
                userText = Prompts.analyzeUser(image.width, image.height, hint, measured),
                imageJpeg = image.jpeg,
            ),
            onThinking = { if (last == null) trySend(AnalysisEvent.Progress(Stage.THINKING)) },
            onText = { text ->
                val p = StreamProgress.of(text)
                // Only emit when something visible changed.
                if (p.stage != last?.stage || p.parts != last?.parts || p.subject != last?.subject) {
                    last = p
                    trySend(p)
                }
            },
        )
        send(AnalysisEvent.Progress(Stage.CHECKING, last?.subject, last?.parts ?: 0))
        val (t, warnings) = postProcess(result.json, image.width, image.height, measured)
        send(AnalysisEvent.Done(t, warnings, result.model))
    }

    companion object {
        /**
         * Parses and repairs a teardown: pins the image frame to the photo we
         * sent, drops anchors outside it, forces a measured envelope and runs
         * the validator.
         */
        fun postProcess(json: String, w: Int, h: Int, measured: Envelope?): TeardownValidator.Result {
            val raw = try {
                TeardownJson.decode(json)
            } catch (e: Exception) {
                throw AiException("Claude's teardown couldn't be read. Try again.", AiException.Kind.BAD_OUTPUT, e)
            }
            var t = raw.copy(
                imageFrame = ImageFrame(w, h),
                parts = raw.parts.map { p ->
                    val a = p.anchor
                    val inFrame = a.isSet && a.x <= w && a.y <= h
                    p.copy(
                        anchor = if (inFrame) a else Point2(),
                        dimensionSource = MeasureSource.AI_ESTIMATE,
                    )
                },
                envelope = raw.envelope.copy(source = MeasureSource.AI_ESTIMATE),
            )
            if (measured != null) {
                val e = t.envelope
                val off = listOf(e.widthMm / measured.widthMm, e.heightMm / measured.heightMm, e.depthMm / measured.depthMm)
                    .any { abs(it - 1.0) > 0.005 }
                t = if (off) TeardownValidator.rescaleTo(t, measured) else t.copy(envelope = measured)
            }
            return TeardownValidator.clean(t)
        }
    }
}

/** Reimagines a teardown in a creative theme. */
class Remixer(private val claude: Claude) {
    suspend fun remix(source: Teardown, theme: String, model: ClaudeModel, depth: AnalysisDepth, onProgress: (AnalysisEvent.Progress) -> Unit = {}): Teardown {
        val r = claude.run(
            Claude.Request(model, depth, Prompts.REMIX_SYSTEM, Prompts.remixUser(source, theme)),
            onText = { onProgress(StreamProgress.of(it)) },
        )
        val t = try {
            TeardownJson.decode(r.json)
        } catch (e: Exception) {
            throw AiException("The remix couldn't be read. Try again.", AiException.Kind.BAD_OUTPUT, e)
        }
        val cleaned = t.copy(
            imageFrame = ImageFrame(),
            envelope = t.envelope.copy(source = MeasureSource.AI_ESTIMATE, tolerancePct = maxOf(20.0, t.envelope.tolerancePct)),
            parts = t.parts.map { it.copy(anchor = Point2(), dimensionSource = MeasureSource.AI_ESTIMATE) },
        )
        return TeardownValidator.clean(cleaned).teardown
    }
}
