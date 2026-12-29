package app.unbuilt.ai

import app.unbuilt.data.settings.AnalysisDepth
import app.unbuilt.data.settings.ClaudeModel
import app.unbuilt.model.TeardownSchema
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.BadRequestException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.helpers.BetaMessageAccumulator
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaBase64ImageSource
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaImageBlockParam
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTextBlockParam
import com.anthropic.models.beta.messages.BetaThinkingConfigAdaptive
import com.anthropic.models.beta.messages.MessageCreateParams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.time.Duration
import java.util.Base64

/** A user-facing failure from an AI call. [message] is safe to show as is. */
class AiException(message: String, val kind: Kind, cause: Throwable? = null) : Exception(message, cause) {
    enum class Kind { NO_KEY, BAD_KEY, RATE_LIMIT, REFUSED, TRUNCATED, NETWORK, BAD_OUTPUT, SERVER }
}

/** What one structured Claude call produced. */
data class ClaudeResult(val json: String, val model: String, val inputTokens: Long, val outputTokens: Long)

/**
 * Thin wrapper over the Anthropic SDK for the two structured calls the app
 * makes. Requests go to the beta Messages endpoint so they can carry
 * server-side refusal fallbacks.
 */
class Claude(private val apiKey: String) {

    private val client: AnthropicClient by lazy {
        AnthropicOkHttpClient.builder()
            .apiKey(apiKey)
            .maxRetries(2)
            .timeout(Duration.ofMinutes(10))
            .build()
    }

    data class Request(
        val model: ClaudeModel,
        val depth: AnalysisDepth,
        val system: String,
        val userText: String,
        val imageJpeg: ByteArray? = null,
        val maxTokens: Long = 32_000,
    )

    /**
     * Streams one structured request to completion. [onText] receives the
     * JSON text produced so far and [onThinking] fires while the model is
     * reasoning, both on a background thread.
     */
    suspend fun run(
        req: Request,
        onThinking: () -> Unit = {},
        onText: (String) -> Unit = {},
    ): ClaudeResult = try {
        stream(build(req), onThinking, onText)
    } catch (e: BadRequestException) {
        // Some models accept a narrower set of options. Retry once with the
        // effort setting removed rather than failing the whole analysis.
        if (!e.message.orEmpty().contains("effort", ignoreCase = true)) throw map(e)
        try {
            stream(build(req, withEffort = false), onThinking, onText)
        } catch (e2: CancellationException) {
            throw e2
        } catch (e2: Exception) {
            throw map(e2)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw map(e)
    }

    private suspend fun stream(
        params: MessageCreateParams,
        onThinking: () -> Unit,
        onText: (String) -> Unit,
    ): ClaudeResult = withContext(Dispatchers.IO) {
        val response = client.beta().messages().createStreaming(params)
        val acc = BetaMessageAccumulator.create()
        val text = StringBuilder()
        coroutineScope {
            val reader = async(Dispatchers.IO) {
                response.use { r ->
                    val it = r.stream().iterator()
                    while (it.hasNext()) {
                        val ev = acc.accumulate(it.next())
                        ev.contentBlockDelta().ifPresent { d ->
                            d.delta().text().ifPresent { t -> text.append(t.text()); onText(text.toString()) }
                            d.delta().thinking().ifPresent { onThinking() }
                        }
                        ev.contentBlockStart().ifPresent { s ->
                            if (s.contentBlock().thinking().isPresent || s.contentBlock().redactedThinking().isPresent) onThinking()
                        }
                    }
                }
            }
            try {
                reader.await()
            } catch (e: CancellationException) {
                // Closing the response unblocks the reader thread.
                runCatching { response.close() }
                throw e
            }
        }
        finish(acc.message())
    }

    private fun finish(msg: BetaMessage): ClaudeResult {
        val stop = msg.stopReason().orElse(null)
        if (stop == BetaStopReason.REFUSAL) {
            val why = msg.stopDetails().flatMap { it.explanation() }.orElse(null)
            throw AiException(
                "Claude declined to analyse this image" + (why?.let { ": $it" } ?: "."),
                AiException.Kind.REFUSED,
            )
        }
        if (stop == BetaStopReason.MAX_TOKENS) {
            throw AiException(
                "The teardown was too long to finish. Try Quick depth or a simpler photo.",
                AiException.Kind.TRUNCATED,
            )
        }
        val json = msg.content().mapNotNull { b -> b.text().map { it.text() }.orElse(null) }.joinToString("")
        if (json.isBlank()) throw AiException("Claude returned no teardown.", AiException.Kind.BAD_OUTPUT)
        val u = msg.usage()
        return ClaudeResult(json, msg.model().asString(), u.inputTokens(), u.outputTokens())
    }

    companion object {
        /** Builds the request. Public so tests can check it without a network. */
        fun build(req: Request, withEffort: Boolean = true): MessageCreateParams {
            val system = BetaTextBlockParam.builder()
                .text(req.system)
                .cacheControl(BetaCacheControlEphemeral.builder().build())
                .build()
            val content = buildList {
                req.imageJpeg?.let { jpeg ->
                    add(
                        BetaContentBlockParam.ofImage(
                            BetaImageBlockParam.builder().source(
                                BetaBase64ImageSource.builder()
                                    .mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG)
                                    .data(Base64.getEncoder().encodeToString(jpeg))
                                    .build(),
                            ).build(),
                        ),
                    )
                }
                add(BetaContentBlockParam.ofText(req.userText))
            }
            val output = BetaOutputConfig.builder().format(
                BetaJsonOutputFormat.builder().schema(schema()).build(),
            )
            if (withEffort) output.effort(BetaOutputConfig.Effort.of(req.depth.effort))

            return MessageCreateParams.builder()
                .model(req.model.id)
                .maxTokens(req.maxTokens)
                .systemOfBetaTextBlockParams(listOf(system))
                .addUserMessageOfContentBlockParams(content)
                .thinking(
                    BetaThinkingConfigAdaptive.builder()
                        .display(BetaThinkingConfigAdaptive.Display.OMITTED)
                        .build(),
                )
                .outputConfig(output.build())
                .fallbacksDefault()
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .build()
        }

        private val cachedSchema: BetaJsonOutputFormat.Schema by lazy {
            val b = BetaJsonOutputFormat.Schema.builder()
            TeardownSchema.schema.forEach { (k, v) -> b.putAdditionalProperty(k, JsonValue.from(plain(v))) }
            b.build()
        }

        fun schema(): BetaJsonOutputFormat.Schema = cachedSchema

        /** kotlinx JSON → plain Kotlin values the SDK's Jackson layer understands. */
        internal fun plain(e: JsonElement): Any? = when (e) {
            is JsonNull -> null
            is JsonObject -> e.mapValues { plain(it.value) }
            is JsonArray -> e.map { plain(it) }
            is JsonPrimitive -> when {
                e.isString -> e.content
                e.booleanOrNull != null -> e.booleanOrNull
                e.longOrNull != null -> e.longOrNull
                else -> e.doubleOrNull
            }
        }

        fun map(e: Throwable): AiException = when (e) {
            is AiException -> e
            is UnauthorizedException -> AiException("Your Anthropic key was rejected. Check it in Settings.", AiException.Kind.BAD_KEY, e)
            is PermissionDeniedException -> AiException("Your Anthropic key can't use this model. Pick another in Settings.", AiException.Kind.BAD_KEY, e)
            is RateLimitException -> AiException("Rate limited by Anthropic. Wait a moment and try again.", AiException.Kind.RATE_LIMIT, e)
            is AnthropicServiceException -> AiException(
                "Anthropic error ${e.statusCode()}: " + (e.apiMessage().orElse(null) ?: e.message ?: "unknown"),
                AiException.Kind.SERVER, e,
            )
            is AnthropicIoException, is java.io.IOException -> AiException("Network problem. Check your connection and try again.", AiException.Kind.NETWORK, e)
            else -> AiException(e.message ?: e.javaClass.simpleName, AiException.Kind.SERVER, e)
        }
    }
}
